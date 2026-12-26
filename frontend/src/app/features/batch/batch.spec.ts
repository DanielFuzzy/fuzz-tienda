import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { Batch, BatchDraft } from '../ingestion/batch.api';
import { MediaItem } from '../media/media.api';
import { Drawer, Load, StandingCymbal } from '../storage/drawers/drawers.api';
import { FlightCase } from '../storage/drawers/flight-case';
import { ChecklistPage } from '../storage/plans/checklist-page';
import { Plan, PlannedCymbal } from '../storage/plans/plans.api';
import { PhotoSorter } from './photo-sorter';
import { ReviewPage } from './review-page';

const load = (cymbals: number, measuredGrams = 0, withUnknownWeight = 0): Load => ({
  cymbals,
  measuredGrams,
  estimatedGrams: 0,
  withMeasuredWeight: cymbals - withUnknownWeight,
  withEstimatedWeight: 0,
  withUnknownWeight,
});

const standing = (id: string, inches: number): StandingCymbal => ({
  id,
  displayName: `Standing ${id}`,
  type: 'CRASH',
  diameterInches: inches,
  weightGrams: 1000,
  weightMeasured: true,
});

function drawer(number: number, first: StandingCymbal[] = []): Drawer {
  return {
    id: `d${number}`,
    number,
    limitGrams: 300_000,
    limitVerified: false,
    notes: null,
    version: 1,
    load: load(first.length, first.length * 1000),
    level: 'LOW',
    balance: { left: load(0), right: load(0), state: 'EMPTY', byWeight: true },
    compartments: Array.from({ length: 8 }, (_, i) => ({
      id: `d${number}c${i + 1}`,
      number: i + 1,
      limits: { maxWeightGrams: null, maxCymbals: null, maxDiameterInches: null, notes: null },
      load: load(i ? 0 : first.length),
      level: 'LOW',
      levelBasis: 'COMPARISON',
      share: null,
      cymbals: i ? [] : first,
    })),
  };
}

const planned = (
  key: string,
  column: number,
  frontToBack: number,
  more: Partial<PlannedCymbal> = {},
): PlannedCymbal => ({
  key,
  cymbalId: null,
  name: `New ${key}`,
  type: 'CRASH',
  diameterInches: 18,
  weightGrams: 1500,
  weightMeasured: true,
  placedAt: null,
  place: {
    drawerId: 'd1',
    drawerNumber: 1,
    compartment: column,
    frontToBack,
    companions: 1,
    indexNow: 0,
    standingNow: 1,
  },
  chosenByOwner: false,
  reasons: ['It has the column to itself.'],
  warnings: [],
  alternatives: [],
  ...more,
});

const plan = (cymbals: PlannedCymbal[], more: Partial<Plan> = {}): Plan => ({
  id: 'b1',
  status: 'READY',
  outdated: false,
  cymbals,
  drawers: [1, 2].map((number) => ({
    drawerId: `d${number}`,
    number,
    limitGrams: 300_000,
    limitVerified: false,
    confirmed: load(1, 1000),
    projected: load(3, 4000, 1),
    projectedLevel: 'LOW',
    columns: [],
  })),
  warnings: [],
  ...more,
});

const draft = (id: string, more: Partial<BatchDraft> = {}): BatchDraft => ({
  id,
  status: 'ANALYZED',
  failure: null,
  name: `New ${id}`,
  sheet: {
    name: `New ${id}`,
    type: 'CRASH',
    diameterInches: 18,
    weightGrams: 1500,
    weightMeasured: true,
    onItsWay: false,
  },
  changedSince: false,
  cymbalId: null,
  ...more,
});

const batch = (more: Partial<Batch> = {}): Batch => ({
  id: 'b1',
  status: 'SORTED',
  createdAt: '2026-12-26T10:00:00Z',
  failure: null,
  groupedBy: null,
  analyst: { available: true, name: 'OpenAI' },
  groups: [],
  drafts: [],
  ...more,
});

let http: HttpTestingController;

beforeEach(() => {
  TestBed.configureTestingModule({
    providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
  });
  http = TestBed.inject(HttpTestingController);
  vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
});

const pageOf = (fixture: ComponentFixture<unknown>) => fixture.nativeElement as HTMLElement;

async function answer(fixture: ComponentFixture<unknown>, url: string, body: object) {
  const request = await vi.waitFor(() => {
    fixture.detectChanges();
    return http.expectOne({ method: 'GET', url });
  });
  request.flush(body);
  await new Promise((resolve) => setTimeout(resolve));
  fixture.detectChanges();
}

function press(fixture: ComponentFixture<unknown>, label: string): void {
  const button = [...pageOf(fixture).querySelectorAll('button')].find(
    (each) => (each.ariaLabel ?? each.textContent).trim() === label,
  );
  expect(button, label).toBeDefined();
  button!.click();
  fixture.detectChanges();
}

describe('PhotoSorter', () => {
  let fixture: ComponentFixture<PhotoSorter>;

  async function show(given: Batch): Promise<void> {
    fixture = TestBed.createComponent(PhotoSorter);
    fixture.componentRef.setInput('batch', given);
    const files = ['p1', 'p2', 'p3'].map((id) => ({
      id,
      kind: 'PHOTO',
      status: 'READY',
      fileName: `${id}.jpg`,
      links: { thumbnail: `/${id}.webp` },
    })) as MediaItem[];
    await answer(fixture, '/api/ingestions/b1/files', files);
  }

  it('lets the owner put photos together, and confirms only when none is left', async () => {
    await show(batch({ status: 'COLLECTING' }));
    press(fixture, 'Select p1.jpg');
    press(fixture, 'Select p3.jpg');
    press(fixture, 'New cymbal');
    const saved = await vi.waitFor(() => http.expectOne('/api/batches/b1/groups'));
    expect(saved.request.body.groups).toEqual([{ id: expect.any(String), photos: ['p1', 'p3'] }]);
    saved.flush(null);
    expect(pageOf(fixture).textContent).toContain('Photos that belong to no cymbal yet: 1.');

    press(fixture, 'Each photo is a cymbal of its own');
    (await vi.waitFor(() => http.expectOne('/api/batches/b1/groups'))).flush(null);
    press(fixture, 'These are 2 cymbals. Go on');
    const confirmed = await vi.waitFor(() => http.expectOne('/api/batches/b1/groups/confirmation'));
    expect(confirmed.request.body).toMatchObject({
      scan: true,
      groups: [{ photos: ['p1', 'p3'] }, { photos: ['p2'] }],
    });
  });

  it('shows why photos were put together, and lets the owner correct it', async () => {
    await show(
      batch({
        status: 'COLLECTING',
        groups: [
          { id: 'g1', photos: ['p1', 'p2'], confidence: 'LOW', evidence: 'Same stain' },
          { id: 'g2', photos: ['p3'], confidence: 'HIGH', evidence: 'Other logo' },
        ],
      }),
    );
    expect(pageOf(fixture).textContent).toContain('Same stain');
    press(fixture, 'Select p2.jpg');
    const groups = pageOf(fixture).querySelectorAll('.group');
    expect(groups[0].textContent).not.toContain('Move the selected photos here');
    [...groups[1].querySelectorAll('button')].at(-1)!.click();
    const saved = await vi.waitFor(() => http.expectOne('/api/batches/b1/groups'));
    expect(saved.request.body.groups).toEqual([
      { id: 'g1', photos: ['p1'] },
      { id: 'g2', photos: ['p3', 'p2'] },
    ]);
  });
});

describe('FlightCase with a plan', () => {
  it('sets several proposed cymbals between those that stand there', async () => {
    const fixture = TestBed.createComponent(FlightCase);
    fixture.componentRef.setInput('drawer', drawer(1, [standing('a', 14), standing('b', 20)]));
    const proposed = (id: string, frontToBack: number, weightKnown = true) => ({
      id,
      diameterInches: 18,
      column: 1,
      frontToBack,
      displayName: id,
      weightKnown,
    });
    // Given in any order. Each index counts everybody.
    fixture.componentRef.setInput('proposed', [proposed('y', 2), proposed('x', 1, false)]);
    fixture.componentRef.setInput('marksUnknown', true);
    const chosen: string[] = [];
    fixture.componentInstance.cymbalChosen.subscribe((id) => chosen.push(id));
    await fixture.whenStable();
    const drawn = [...pageOf(fixture).querySelectorAll('.cymbal')];
    expect(drawn.map((each) => each.getAttribute('data-cymbal')).reverse()).toEqual([
      'a',
      'x',
      'y',
      'b',
    ]);
    expect(drawn.filter((each) => each.classList.contains('preview'))).toHaveLength(2);
    expect(pageOf(fixture).querySelectorAll('.mark')).toHaveLength(1);
    expect(pageOf(fixture).querySelector('.hit')!.getAttribute('aria-label')).toContain(
      '2 proposed',
    );
    drawn[1].dispatchEvent(new MouseEvent('click', { bubbles: true }));
    expect(chosen).toEqual(['y']);
  });
});

describe('ReviewPage', () => {
  let fixture: ComponentFixture<ReviewPage>;

  async function show(given: Batch, proposal: Plan): Promise<void> {
    fixture = TestBed.createComponent(ReviewPage);
    fixture.componentRef.setInput('id', 'b1');
    await answer(fixture, '/api/batches/b1', given);
    await answer(fixture, '/api/storage/plans/b1', proposal);
  }

  const cards = () => [...pageOf(fixture).querySelectorAll('.cards > li')];

  it('shows a place for each, and says what is not known about the weight', async () => {
    const guess = { ...draft('y').sheet!, weightMeasured: false };
    const unknown = { ...draft('z').sheet!, weightGrams: null, weightMeasured: false };
    await show(
      batch({
        drafts: [draft('x'), draft('y', { sheet: guess }), draft('z', { sheet: unknown })],
      }),
      plan([
        planned('x', 1, 1),
        planned('y', 8, 0),
        planned('z', 3, 0, { weightGrams: null, warnings: ['Its weight is unknown.'] }),
      ]),
    );
    expect(cards().map((each) => each.querySelector('.where')!.textContent)).toEqual([
      expect.stringContaining('Drawer 1, C1'),
      expect.stringContaining('Drawer 1, C8'),
      expect.stringContaining('Drawer 1, C3'),
    ]);
    expect(cards().map((each) => each.querySelector('.weight')!.textContent)).toEqual([
      'Weighed',
      'Estimated weight',
      'Weight unknown',
    ]);
    await answer(fixture, '/api/storage/drawers', {
      drawers: [drawer(1, [standing('a', 14)]), drawer(2)],
    });
    const text = pageOf(fixture).textContent;
    expect(pageOf(fixture).querySelectorAll('.cymbal.preview')).toHaveLength(3);
    expect(text).toContain('1 of unknown weight');
    expect(text).toContain('at least 4 kg');
    const loads = [...pageOf(fixture).querySelectorAll('.load')];
    expect(loads).toHaveLength(2);
    loads.forEach((each) => expect(each.textContent).not.toContain('load: Low'));
    expect(text).toContain('approximate limit, not verified');
  });

  it('keeps those that were registered and offers only the failed one again', async () => {
    const drafts = [draft('x'), draft('y')];
    await show(batch({ drafts }), plan([planned('x', 1, 1), planned('y', 8, 0)]));
    press(fixture, 'Register 2 cymbals');
    const first = http.expectOne('/api/batches/b1/registrations');
    expect(first.request.body).toEqual({ drafts: ['x', 'y'] });
    first.flush([
      { draftId: 'x', cymbalId: 'c1', problem: null },
      { draftId: 'y', cymbalId: null, problem: 'Choose the currency of the amounts' },
    ]);
    await answer(
      fixture,
      '/api/batches/b1',
      batch({ drafts: [draft('x', { status: 'CONFIRMED', cymbalId: 'c1' }), draft('y')] }),
    );
    await answer(
      fixture,
      '/api/storage/plans/b1',
      plan([planned('x', 1, 1, { cymbalId: 'c1' }), planned('y', 8, 0)]),
    );
    expect(TestBed.inject(Router).navigate).not.toHaveBeenCalled();
    expect(cards()[0].textContent).toContain('Registered');
    expect(cards()[1].textContent).toContain('Choose the currency of the amounts');

    press(fixture, 'Register 1 cymbal');
    const again = http.expectOne('/api/batches/b1/registrations');
    expect(again.request.body).toEqual({ drafts: ['y'] });
    again.flush([{ draftId: 'y', cymbalId: 'c2', problem: null }]);
    await vi.waitFor(() =>
      expect(TestBed.inject(Router).navigate).toHaveBeenCalledWith(['/storage/plans', 'b1']),
    );
  });

  it('changes one place in the picture, only after the owner asked for it', async () => {
    await show(batch({ drafts: [draft('x')] }), plan([planned('x', 1, 1)]));
    await answer(fixture, '/api/storage/drawers', { drawers: [drawer(1), drawer(2)] });
    const bays = pageOf(fixture).querySelectorAll('.hit');
    bays[12].dispatchEvent(new MouseEvent('click', { bubbles: true }));
    http.expectNone({ method: 'PUT' });

    press(fixture, 'Change the place of New x');
    bays[12].dispatchEvent(new MouseEvent('click', { bubbles: true }));
    const request = http.expectOne('/api/storage/plans/b1/cymbals/x/place');
    expect(request.request.body).toEqual({ drawerId: 'd2', compartment: 5, frontToBack: null });
  });

  it('calculates again by itself when the drawers have changed', async () => {
    await show(batch({ drafts: [draft('x')] }), plan([planned('x', 1, 1)], { outdated: true }));
    http.expectOne({ method: 'POST', url: '/api/storage/plans/b1/calculation' }).flush(null);
  });
});

describe('ChecklistPage', () => {
  it('stores only what the owner confirms', async () => {
    const fixture = TestBed.createComponent(ChecklistPage);
    fixture.componentRef.setInput('id', 'b1');
    const all = [
      planned('x', 8, 0, { cymbalId: 'c1' }),
      planned('y', 1, 0, { cymbalId: 'c2' }),
      planned('z', 1, 1, { cymbalId: 'c3' }),
    ];
    const status = 'AWAITING_PHYSICAL_PLACEMENT';
    await answer(fixture, '/api/storage/plans/b1', plan(all, { status }));
    const names = () =>
      [...pageOf(fixture).querySelectorAll('ol.list strong')].map((each) => each.textContent);
    // Column by column, and the one at the back goes in first.
    expect(names()).toEqual(['New z', 'New y', 'New x']);
    expect(pageOf(fixture).textContent).toContain('0 of 3 are in their place');

    for (const box of [...pageOf(fixture).querySelectorAll<HTMLInputElement>('.tick input')].slice(
      0,
      2,
    )) {
      box.click();
    }
    fixture.detectChanges();
    press(fixture, 'The 2 selected are there now');
    const request = http.expectOne('/api/storage/plans/b1/placements');
    expect(request.request.body).toEqual({ cymbals: ['z', 'y'] });
    request.flush([
      { key: 'z', problem: null },
      { key: 'y', problem: 'This could not be saved. Try it again' },
    ]);
    all[2] = { ...all[2], placedAt: '2026-12-26T11:00:00Z' };
    await answer(fixture, '/api/storage/plans/b1', plan(all, { status: 'PARTIALLY_CONFIRMED' }));
    expect(names()).toEqual(['New y', 'New x']);
    expect(pageOf(fixture).textContent).toContain('This could not be saved. Try it again');
    expect(pageOf(fixture).textContent).toContain('1 of 3 are in their place');
  });
});
