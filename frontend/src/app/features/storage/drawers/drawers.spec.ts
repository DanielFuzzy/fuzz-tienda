import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { COLUMN_SHAPES, standingShapes } from '../../../shared/flight-case/case-geometry';
import { CymbalDrawer } from './cymbal-drawer';
import { Column, Drawer, Load, PlaceOption, StandingCymbal } from './drawers.api';
import { DrawersPage } from './drawers-page';
import { FlightCase } from './flight-case';
import { PlacePage } from './place-page';

const NONE: Load = {
  cymbals: 0,
  measuredGrams: 0,
  estimatedGrams: 0,
  withMeasuredWeight: 0,
  withEstimatedWeight: 0,
  withUnknownWeight: 0,
};

function cymbal(id: string, inches: number, grams: number | null, measured = true) {
  return {
    id,
    displayName: `Cymbal ${id}`,
    type: 'CRASH',
    diameterInches: inches,
    weightGrams: grams,
    weightMeasured: measured && grams !== null,
  } as StandingCymbal;
}

function loadOf(cymbals: StandingCymbal[]): Load {
  const sum = (some: StandingCymbal[]) => some.reduce((all, each) => all + each.weightGrams!, 0);
  const measured = cymbals.filter((each) => each.weightMeasured);
  const unknown = cymbals.filter((each) => each.weightGrams === null);
  const estimated = cymbals.filter((each) => !measured.includes(each) && !unknown.includes(each));
  return {
    cymbals: cymbals.length,
    measuredGrams: sum(measured),
    estimatedGrams: sum(estimated),
    withMeasuredWeight: measured.length,
    withEstimatedWeight: estimated.length,
    withUnknownWeight: unknown.length,
  };
}

function drawer(number: number, contents: Record<number, StandingCymbal[]> = {}): Drawer {
  return {
    id: `d${number}`,
    number,
    limitGrams: 300_000,
    limitVerified: false,
    notes: null,
    version: 4,
    load: loadOf(Object.values(contents).flat()),
    level: 'LOW',
    balance: { left: NONE, right: NONE, state: 'EMPTY', byWeight: true },
    compartments: Array.from({ length: 8 }, (_, i): Column => {
      const cymbals = contents[i + 1] ?? [];
      return {
        id: `d${number}c${i + 1}`,
        number: i + 1,
        limits: { maxWeightGrams: null, maxCymbals: null, maxDiameterInches: null, notes: null },
        load: loadOf(cymbals),
        level: cymbals.length ? 'LOW' : 'EMPTY',
        levelBasis: 'COMPARISON',
        share: null,
        cymbals,
      };
    }),
  };
}

const state = (first: Drawer, second: Drawer, more: object = {}) => ({
  collection: 5,
  load: loadOf([...first.compartments, ...second.compartments].flatMap((each) => each.cymbals)),
  drawers: [first, second],
  takenOut: [],
  notStored: [],
  ...more,
});

const bays = (page: ParentNode) => [...page.querySelectorAll<SVGElement>('.hit')];
const tap = (element: Element) => element.dispatchEvent(new MouseEvent('click', { bubbles: true }));

beforeEach(() => {
  TestBed.configureTestingModule({
    providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
  });
});

describe('the shape of the case', () => {
  it('has eight columns from left to right', () => {
    expect(COLUMN_SHAPES.map((each) => each.number)).toEqual([1, 2, 3, 4, 5, 6, 7, 8]);
    const xs = COLUMN_SHAPES.map((each) => each.label[0]);
    expect(xs).toEqual([...xs].sort((a, b) => a - b));
  });

  it('stands cymbals on their edge, to scale, the first one in front', () => {
    const [front, back] = standingShapes(3, [20, 20]);
    expect(front.ry).toBeGreaterThan(front.rx * 3);
    // Lower in the picture is nearer.
    expect(front.y + front.ry).toBeGreaterThan(back.y + back.ry);
    const [small] = standingShapes(3, [10]);
    const [large] = standingShapes(3, [20]);
    expect(large.ry / small.ry).toBeCloseTo(2);
  });

  it('keeps many cymbals inside their column', () => {
    const shapes = standingShapes(1, Array(30).fill(14));
    expect(Math.max(...shapes.map((each) => each.y + each.ry))).toBeLessThan(456);
    expect(Math.min(...shapes.map((each) => each.y))).toBeGreaterThan(228);
  });
});

describe('FlightCase', () => {
  let fixture: ComponentFixture<FlightCase>;
  let page: HTMLElement;

  async function show(shown: Drawer): Promise<void> {
    fixture = TestBed.createComponent(FlightCase);
    fixture.componentRef.setInput('drawer', shown);
    page = fixture.nativeElement;
    await fixture.whenStable();
  }

  it('shows an empty case with exactly eight named columns', async () => {
    await show(drawer(1));
    expect(bays(page)).toHaveLength(8);
    expect(bays(page).map((bay) => bay.getAttribute('aria-label'))).toEqual(
      [1, 2, 3, 4, 5, 6, 7, 8].map((n) => `C${n}, 0 cymbals`),
    );
    expect(
      [...page.querySelectorAll('.label text')].map((each) => each.textContent.trim()),
    ).toEqual(['C1', 'C2', 'C3', 'C4', 'C5', 'C6', 'C7', 'C8']);
    expect(page.querySelector('.cymbal')).toBeNull();
  });

  it('draws each real cymbal in its column, the front one over the others', async () => {
    const contents = { 5: [cymbal('a', 14, 900), cymbal('b', 18, null)] };
    await show(drawer(1, contents));
    const drawn = [...page.querySelectorAll('[data-column="5"] .cymbal')];
    expect(drawn.map((each) => each.getAttribute('data-cymbal'))).toEqual(['b', 'a']);
    expect(page.querySelectorAll('.cymbal')).toHaveLength(2);
    expect(bays(page)[4].getAttribute('aria-label')).toBe(
      'C5, 2 cymbals, 0.9 kg measured, 1 of unknown weight, load: Low',
    );

    // The view of the case decides how much of the face is seen, and from which side.
    expect(drawn[0].querySelector('image')!.getAttribute('href')).toMatch(
      /^\/case\/cymbal-0-(gold|bronze|dark)\.webp$/,
    );
    expect(drawn[0].getAttribute('transform')).toContain('scale(-');

    const opened = vi.fn();
    fixture.componentInstance.cymbalChosen.subscribe(opened);
    tap(drawn[1]);
    expect(opened).toHaveBeenCalledWith('a');
  });

  it('takes the colours from the server', async () => {
    const shown = drawer(1, { 1: [cymbal('a', 14, 900)] });
    shown.compartments[0].level = 'HIGH';
    await show(shown);
    expect(page.querySelector('[data-column="1"]')!.classList).toContain('high');
    expect(page.querySelector('[data-column="2"]')!.classList).toContain('empty');
  });

  it('can be used with the keyboard, and tells the choice from the recommendation', async () => {
    await show(drawer(1));
    const chosen = vi.fn();
    fixture.componentInstance.columnChosen.subscribe(chosen);
    bays(page)[2].dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter' }));
    expect(chosen).toHaveBeenCalledWith(3);

    fixture.componentRef.setInput('selected', 3);
    fixture.componentRef.setInput('recommended', 6);
    await fixture.whenStable();
    expect(bays(page)[2].getAttribute('aria-pressed')).toBe('true');
    expect(bays(page)[5].getAttribute('aria-pressed')).toBe('false');
    expect(bays(page)[5].getAttribute('aria-label')).toContain('Recommended');
    expect(page.querySelector('.selected')!.getAttribute('d')).toBe(COLUMN_SHAPES[2].outline);
    expect(page.querySelector('.recommended')!.getAttribute('d')).toBe(COLUMN_SHAPES[5].outline);
  });
});

describe('DrawersPage', () => {
  let http: HttpTestingController;
  let fixture: ComponentFixture<DrawersPage>;
  let page: HTMLElement;
  let plans: object[] = [];
  let scans: object[] = [];

  async function open(answer: object, inputs: Record<string, string> = {}): Promise<void> {
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(DrawersPage);
    Object.entries(inputs).forEach(([name, value]) => fixture.componentRef.setInput(name, value));
    page = fixture.nativeElement;
    fixture.detectChanges();
    http.expectOne('/api/storage/drawers').flush(answer);
    http.expectOne('/api/storage/drawers/rebalance').flush(null);
    http
      .expectOne('/api/qr-labels?status=ASSIGNED&size=100')
      .flush({ items: [{ cymbal: { id: 'a' } }], total: 1, page: 0, size: 100 });
    http.expectOne('/api/storage/units').flush([]);
    http.expectOne('/api/storage/plans').flush(plans);
    http.expectOne('/api/batches').flush(scans);
    http.expectOne('/api/ingestions').flush({ drafts: [] });
    await fixture.whenStable();
  }

  async function click(label: string): Promise<void> {
    const found = [...page.querySelectorAll('button')].find(
      (each) => each.textContent.trim() === label || each.getAttribute('aria-label') === label,
    );
    found!.click();
    await fixture.whenStable();
  }

  const panel = () => page.querySelector('cv-column-panel')!.textContent.replace(/\s+/g, ' ');

  it('guides the owner when both drawers are empty', async () => {
    await open(state(drawer(1), drawer(2)));
    expect(page.textContent).toContain('Both drawers are empty.');
    expect(bays(page)).toHaveLength(16);
    expect(page.textContent).toContain('no safety rating');
    expect(page.textContent).toContain('Approximate limit, not verified.');
  });

  it('leads back to an unfinished scan', async () => {
    scans = [{ id: 's1', createdAt: '2026-12-26T10:00:00Z', status: 'SORTED', cymbals: 3 }];
    await open(state(drawer(1), drawer(2)));
    scans = [];
    expect(page.textContent).toContain('Scans and emails you have not finished: 1.');
    expect(page.querySelector('a[href="/scan/s1"]')).not.toBeNull();
  });

  it('opens the cymbal of a scanned label', async () => {
    await open(state(drawer(1), drawer(2)));
    const navigate = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
    await click('Scan QR');
    const typed = page.querySelector<HTMLInputElement>('#typed-code')!;
    typed.value = 'CV-1';
    typed.form!.dispatchEvent(new Event('submit'));
    http
      .expectOne((each) => each.url.startsWith('/api/qr-labels/'))
      .flush({ id: 'l1', status: 'ASSIGNED', cymbal: { id: 'a' } });
    await vi.waitFor(() => expect(navigate).toHaveBeenCalledWith(['/cymbals', 'a']));
  });

  it('keeps planned cymbals out of the drawers, and only leads to their plan', async () => {
    plans = [{ id: 'b1', createdAt: '2026-12-26T10:00:00Z', waiting: 7, placed: 0 }];
    await open(state(drawer(1), drawer(2)));
    plans = [];
    expect(page.querySelectorAll('.cymbal')).toHaveLength(0);
    expect(page.textContent).toContain('Registered cymbals still to be put away: 7.');
    expect(page.querySelector('a[href="/storage/plans/b1"]')).not.toBeNull();
  });

  /** Looking into a column asks for pictures, which do not matter here. */
  async function choose(bay: number): Promise<void> {
    tap(bays(page)[bay]);
    fixture.detectChanges();
    http
      .match((each) => /faces|covers|assessments/.test(each.url))
      .forEach((each) => each.flush([]));
    await fixture.whenStable();
  }

  it('shows the chosen column with its real contents, from either drawer', async () => {
    const first = drawer(1, { 3: [cymbal('a', 14, 900), cymbal('b', 18, 1500, false)] });
    const second = drawer(2, { 8: [cymbal('c', 20, null)] });
    await open(state(first, second));
    await choose(2);
    expect(panel()).toContain('Drawer 1 · Column 3');
    expect(panel()).toContain('0.9 kg measured, 1.5 kg estimated');
    expect(panel()).toMatch(/1\s*Cymbal a\s*14″ · 900 g · QR label\s*Front/);
    expect(panel()).toMatch(/2\s*Cymbal b\s*18″ · 1,500 g, not measured · no QR label/);

    await choose(15);
    expect(panel()).toContain('Drawer 2 · Column 8');
    expect(panel()).toContain('1 of unknown weight');
  });

  it('opens at the column another page points to', async () => {
    await open(state(drawer(1), drawer(2, { 7: [cymbal('c', 20, 2000)] })), {
      drawer: '2',
      column: '7',
    });
    expect(panel()).toContain('Drawer 2 · Column 7');
    expect(bays(page)).toHaveLength(16);
  });

  it('says what to move aside, and records the removal only after that', async () => {
    const contents = { 1: [cymbal('a', 14, 900), cymbal('b', 18, 1500)] };
    await open(state(drawer(1, contents), drawer(2)));
    await click('What to do with Cymbal b');
    await click('Take out');
    http.expectNone('/api/cymbals/b/drawer/removal');
    expect(page.querySelector('.front-list')!.textContent).toContain('Cymbal a');

    await click('I took it out');
    const request = http.expectOne('/api/cymbals/b/drawer/removal');
    expect(request.request.body).toEqual({ drawerVersion: 4, reason: null });
    request.flush({ detail: 'It changed' }, { status: 409, statusText: 'Conflict' });
    await vi.waitFor(() => {
      fixture.detectChanges();
      http.expectOne('/api/storage/drawers').flush(state(drawer(1, contents), drawer(2)));
    });
    http.expectOne('/api/storage/drawers/rebalance').flush(null);
    await fixture.whenStable();
    expect(page.querySelector('[role=alert]')!.textContent).toContain('It changed');
  });

  describe('looking into a column', () => {
    const three = [cymbal('a', 14, 900), cymbal('b', 18, null), cymbal('c', 16, 1200, false)];
    const explorer = () => page.querySelector('cv-column-explorer');
    const row = () =>
      [...page.querySelectorAll('cv-cymbal-row .cymbal')].map((each) =>
        each.getAttribute('data-cymbal'),
      );
    const quick = () => page.querySelector('.quick')!.textContent.replace(/\s+/g, ' ');
    let navigate: ReturnType<typeof vi.spyOn>;

    async function lookInto(contents: StandingCymbal[]): Promise<void> {
      navigate = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
      await open(state(drawer(1, { 8: contents }), drawer(2)));
      tap(bays(page)[7]);
      fixture.detectChanges();
    }

    async function answerPictures(): Promise<void> {
      http
        .expectOne('/api/studio/faces?cymbalIds=a,b,c')
        .flush([{ cymbalId: 'a', front: '/a-front.webp', back: '/a-back.webp' }]);
      http
        .expectOne('/api/media/covers?cymbalIds=a,b,c')
        .flush([{ cymbalId: 'b', thumbnail: '/b-photo.webp' }]);
      http
        .expectOne('/api/cymbals/a/condition-assessments')
        .flush([{ id: '1', grade: 'EXCELLENT' }]);
      await fixture.whenStable();
    }

    it('shows its cymbals from front to back, each with its own picture', async () => {
      await lookInto(three);
      await answerPictures();
      expect(row()).toEqual(['a', 'b', 'c']);
      expect(
        [...page.querySelectorAll('cv-cymbal-row img')].map((each) => each.getAttribute('src')),
      ).toEqual(['/a-front.webp', '/b-photo.webp', '/case/cymbal-face.webp']);
      expect(quick()).toContain('Cymbal a');
      expect(quick()).toContain('C8, no. 1 from the front · Excellent · QR label');
      expect(page.querySelector<HTMLElement>('.camera')!.inert).toBe(true);
      expect(navigate).toHaveBeenLastCalledWith(
        [],
        expect.objectContaining({
          queryParams: { drawer: 1, column: 8, look: 1, cymbal: null },
        }),
      );
    });

    it('turns only the cymbal whose back was photographed', async () => {
      await lookInto(three);
      await answerPictures();
      await click('See the back');
      expect(page.querySelector('.current img')!.getAttribute('src')).toBe('/a-back.webp');
      page.querySelectorAll<HTMLElement>('cv-cymbal-row .cymbal')[1].click();
      fixture.detectChanges();
      http.expectOne('/api/cymbals/b/condition-assessments').flush([]);
      await fixture.whenStable();
      expect(quick()).toContain('Condition not assessed');
      expect(quick()).toContain('This is the middle of its photo.');
      expect(quick()).not.toContain('See the back');
    });

    it('changes nothing in the storage, and leads out with Escape', async () => {
      await lookInto(three);
      await answerPictures();
      document.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape' }));
      await vi.waitFor(() => {
        fixture.detectChanges();
        expect(explorer()).toBeNull();
      });
      expect(page.querySelector<HTMLElement>('.camera')!.inert).toBe(false);
      expect(navigate).toHaveBeenLastCalledWith(
        [],
        expect.objectContaining({ queryParams: { drawer: 1, column: 8 } }),
      );
      http.verify();
    });

    it('says so when the column is empty', async () => {
      await lookInto([]);
      await fixture.whenStable();
      expect(explorer()!.textContent).toContain('Nothing stands in this column.');
      expect(page.querySelector('.quick')).toBeNull();
      http.verify();
    });

    it('begins with the cymbal that was pressed in the case', async () => {
      navigate = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
      await open(state(drawer(1, { 2: three }), drawer(2)));
      tap(page.querySelector('[data-cymbal="b"]')!);
      fixture.detectChanges();
      expect(quick()).toContain('Cymbal b');
      expect(quick()).toContain('C2, no. 2 from the front');
    });
  });
});

describe('PlacePage', () => {
  let http: HttpTestingController;
  let fixture: ComponentFixture<PlacePage>;
  let page: HTMLElement;

  const option = (drawerNumber: number, compartment: number, frontToBack = 0): PlaceOption => ({
    drawerId: `d${drawerNumber}`,
    drawerNumber,
    drawerVersion: 4,
    compartment,
    frontToBack,
    current: false,
    drawerBefore: NONE,
    drawerAfter: loadOf([cymbal('x', 18, 1500)]),
    compartmentBefore: NONE,
    compartmentAfter: loadOf([cymbal('x', 18, 1500)]),
    reasons: ['The column is empty.'],
  });

  async function open(advice: object): Promise<void> {
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(PlacePage);
    fixture.componentRef.setInput('id', 'x');
    page = fixture.nativeElement;
    fixture.detectChanges();
    http.expectOne('/api/cymbals/x/drawer/recommendation').flush({
      cymbal: cymbal('x', 18, 1500),
      options: [option(1, 8, 1), option(2, 1)],
      rejections: [{ drawerNumber: 1, compartment: 4, reason: 'This column is full' }],
      warnings: ['The limit of drawer 1 is approximate and not verified.'],
      ...advice,
    });
    http
      .expectOne('/api/storage/drawers')
      .flush(state(drawer(1, { 8: [cymbal('a', 14, 900)] }), drawer(2)));
    await fixture.whenStable();
  }

  async function click(label: string): Promise<void> {
    [...page.querySelectorAll('button')].find((each) => each.textContent.trim() === label)!.click();
    await fixture.whenStable();
  }

  it('highlights the recommendation in both cases and records it only when confirmed', async () => {
    await open({});
    expect(bays(page)).toHaveLength(16);
    expect(page.querySelectorAll('.recommended')).toHaveLength(1);
    expect(bays(page)[7].getAttribute('aria-label')).toContain('Recommended');
    expect(page.querySelector('[data-column="8"] .preview')).not.toBeNull();
    const advice = page.querySelector('.advice')!.textContent.replace(/\s+/g, ' ');
    expect(advice).toContain('Drawer 1, C8');
    expect(advice).toContain('→ 1.5 kg measured');
    expect(advice).toMatch(/Move them aside first:\s*Cymbal a/);
    expect(advice).toContain('approximate and not verified');
    http.expectNone('/api/cymbals/x/drawer/placement');

    await click("It's there now");
    expect(http.expectOne('/api/cymbals/x/drawer/placement').request.body).toEqual({
      drawerId: 'd1',
      drawerVersion: 4,
      compartment: 8,
      frontToBack: 1,
      reason: null,
    });
  });

  it('lets the owner look at any other column', async () => {
    await open({});
    tap(bays(page)[8]);
    await fixture.whenStable();
    expect(page.querySelector('.advice h2')!.textContent).toContain('Drawer 2, C1');
    expect(page.querySelector('.advice')!.textContent).toContain('Your choice');

    tap(bays(page)[3]);
    await fixture.whenStable();
    expect(page.querySelector('.advice [role=alert]')!.textContent).toContain(
      'This column is full',
    );
    expect(page.textContent).not.toContain("It's there now");
  });

  it('asks for the weight, but does not insist', async () => {
    await open({ cymbal: cymbal('x', 18, null) });
    expect(page.textContent).toContain('weight unknown');
    page.querySelector<HTMLInputElement>('#place-weight')!.value = '1480';
    await click('Save weight');
    expect(http.expectOne('/api/cymbals/x/weight').request.body).toEqual({
      weightGrams: 1480,
      weightSource: 'MEASURED',
    });
    await click('Go on without it');
    expect(page.querySelector('#place-weight')).toBeNull();
  });

  it('says so when no column is suitable', async () => {
    await open({
      options: [],
      warnings: ['No column can take this cymbal within the limits you set.'],
    });
    expect(page.textContent).toContain('No suitable column');
    expect(page.textContent).toContain('No column can take this cymbal within the limits you set.');
    expect(page.textContent).not.toContain("It's there now");
  });
});

describe('CymbalDrawer', () => {
  it('leads a cymbal that is out back to its place', async () => {
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(CymbalDrawer);
    fixture.componentRef.setInput('cymbalId', 'x');
    fixture.detectChanges();
    http.expectOne('/api/cymbals/x/drawer').flush({
      place: null,
      takenOut: { drawerNumber: 2, compartment: 7, drawerVersion: 9 },
      movements: [
        {
          cymbal: { id: 'x', displayName: 'X' },
          kind: 'TAKEN_OUT',
          from: { unitName: 'Drawer 2', placeName: 'C7', frontToBack: 0 },
          to: null,
          reason: 'a gig',
          occurredAt: '2026-12-25T10:00:00Z',
        },
      ],
    });
    await fixture.whenStable();
    const page: HTMLElement = fixture.nativeElement;
    expect(page.textContent).toContain('Its place is drawer 2, C7');
    expect(page.querySelector('ol')!.textContent).toContain('a gig');
    [...page.querySelectorAll('button')]
      .find((each) => each.textContent.includes('back in its place'))!
      .click();
    expect(http.expectOne('/api/cymbals/x/drawer/return').request.body).toEqual({
      drawerVersion: 9,
    });
  });
});
