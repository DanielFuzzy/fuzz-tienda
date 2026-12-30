import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { Batch, BatchDraft } from '../ingestion/batch.api';
import { FoundCode, Proposal } from '../ingestion/ingestion.api';
import { PendingScan } from '../ingestion/pending-scan';
import { ScanNote } from '../ingestion/scan-note';
import { MediaItem } from '../media/media.api';
import { PricedCymbal } from '../pricing/pricing.api';
import { Drawer, Load, StandingCymbal } from '../storage/drawers/drawers.api';
import { FlightCase } from '../storage/drawers/flight-case';
import { ChecklistPage } from '../storage/plans/checklist-page';
import { Plan, PlannedCymbal } from '../storage/plans/plans.api';
import { PhotoSorter } from './photo-sorter';
import { ScanBatchPage } from './scan-batch-page';
import { ScanIntake } from './scan-intake';
import { ScanQueue } from './scan-queue';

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
  version: 1,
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
  note: null,
  failure: null,
  groupedBy: null,
  analyst: { available: true, name: 'OpenAI', listens: true },
  groups: [],
  drafts: [],
  ...more,
});

const priceView = (approved: number | null) => ({
  currency: 'MXN',
  suggestion: {
    price: 2000,
    lowest: 1,
    highest: 3000,
    confidence: 'LOW',
    evidence: [],
    reasons: [],
  },
  decision: approved && { kind: 'ACCEPTED', approved, decidedAt: '2026-12-29T10:00:00Z' },
  approvedBefore: null,
  research: { available: true, searching: false, finishedAt: null, failed: false, found: 0 },
  cost: { total: null, complete: true, lines: [] },
  profit: null,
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

describe('ScanQueue', () => {
  let fixture: ComponentFixture<ScanQueue>;

  const found = (field: Proposal['field'], value: string, more: Partial<Proposal> = {}) => ({
    id: `${field} ${value}`,
    field,
    value,
    confidence: 'HIGH' as const,
    mediaId: 'p1',
    evidence: `Seen ${value}`,
    ...more,
  });
  const NAMED = [
    found('MANUFACTURER', 'Paiste'),
    found('PRODUCT_LINE', '2002'),
    found('MODEL_NAME', 'Crash'),
    found('TYPE', 'CRASH'),
  ];

  async function show(given: Batch): Promise<void> {
    fixture = TestBed.createComponent(ScanQueue);
    fixture.componentRef.setInput('batch', given);
    await answer(fixture, '/api/ingestions/b1/files', []);
  }

  async function read(id: string, proposals: Proposal[], codes: FoundCode[] = []): Promise<void> {
    await answer(fixture, `/api/ingestions/${id}`, { id, note: null, failure: null, proposals });
    await answer(fixture, `/api/ingestions/${id}/files`, []);
    await answer(fixture, `/api/ingestions/${id}/labels`, { searching: false, found: codes });
  }

  /** The price is a part of its own, with tests of its own. */
  async function price(id: string, approved: number | null = 2000): Promise<PricedCymbal> {
    const request = await vi.waitFor(() => {
      fixture.detectChanges();
      return http.expectOne({ method: 'PUT', url: `/api/draft-prices/${id}` });
    }, 3000);
    request.flush(priceView(approved));
    await new Promise((resolve) => setTimeout(resolve));
    fixture.detectChanges();
    return request.request.body;
  }

  const heading = () => pageOf(fixture).querySelector('h2')!.textContent.trim();
  const row = (name: string) =>
    [...pageOf(fixture).querySelectorAll('.row')].find((each) =>
      each.querySelector('dt')!.textContent.includes(name),
    )!;
  function enter(field: string, value: string): void {
    const input = pageOf(fixture).querySelector<HTMLInputElement>(`#fact-${field}`)!;
    input.value = value;
    input.dispatchEvent(new Event('input'));
    fixture.detectChanges();
  }
  const approve = () =>
    [...pageOf(fixture).querySelectorAll('button')].find(
      (each) => each.textContent.trim() === 'Approve',
    )!;

  it('offers what is ready while the others are still being read', async () => {
    const drafts = [
      draft('x', { status: 'ANALYZING' }),
      draft('y'),
      draft('z', { status: 'ANALYZING' }),
    ];
    await show(batch({ drafts }));
    await read('y', [...NAMED, found('DIAMETER_INCHES', '18')]);
    expect(heading()).toBe('Cymbal 2');
    expect(pageOf(fixture).textContent).toContain('to approve: 1 · still being read: 2');

    // Another one gets ready. It must not push away what the owner is looking at.
    fixture.componentRef.setInput('batch', batch({ drafts: [draft('x'), draft('y'), drafts[2]] }));
    fixture.detectChanges();
    expect(heading()).toBe('Cymbal 2');

    expect(approve().disabled).toBe(true);
    expect(pageOf(fixture).textContent).toContain('Approve a selling price first.');
    expect(await price('y')).toMatchObject({ modelName: 'Crash', diameterInches: 18, paid: null });
    press(fixture, 'Approve');
    const request = http.expectOne('/api/batches/b1/drafts/y/approval');
    expect(request.request.body).toEqual({
      proposals: [...NAMED, found('DIAMETER_INCHES', '18')].map((each) => each.id),
      entered: {},
      weighed: false,
      label: null,
    });
    request.flush({ cymbalId: 'c1' });
    await vi.waitFor(() => {
      fixture.detectChanges();
      expect(heading()).toBe('Cymbal 1');
    });
  });

  it('stays with a cymbal that is being read until one is ready', async () => {
    const being = (...ids: string[]) =>
      ['x', 'y', 'z'].map((id) => draft(id, ids.includes(id) ? { status: 'ANALYZING' } : {}));
    const refresh = (drafts: Batch['drafts']) => {
      fixture.componentRef.setInput('batch', batch({ drafts }));
      fixture.detectChanges();
    };
    await show(batch({ drafts: being('x', 'y', 'z') }));
    expect(heading()).toBe('Cymbal 1');
    refresh(being('x', 'y', 'z'));
    refresh(being('x', 'y', 'z'));
    expect(heading()).toBe('Cymbal 1');
    refresh(being('x', 'y'));
    expect(heading()).toBe('Cymbal 3');
  });

  it('asks for what is missing, and sends only what is shown', async () => {
    await show(batch({ drafts: [draft('x')] }));
    await read('x', [
      ...NAMED,
      found('MODEL_NAME', 'Medium', { confidence: 'LOW' }),
      found('SERIAL_NUMBER', '831204', { confidence: 'LOW' }),
      found('DEFECT', 'CRACK', { confidence: 'LOW' }),
    ]);
    expect(approve().disabled).toBe(true);
    expect(pageOf(fixture).textContent).toContain('Still missing: Diameter, Overall condition.');
    expect(pageOf(fixture).textContent).toContain('The photos disagree. Which one is right?');

    press(fixture, 'It is not damaged there');
    press(fixture, 'Leave out: Serial number');
    row('Model name').querySelectorAll('input')[1].click();
    enter('DIAMETER_INCHES', '20');
    enter('WEIGHT_GRAMS', '2300');
    row('Weight').querySelector<HTMLInputElement>('[type=checkbox]')!.click();
    fixture.detectChanges();
    expect(await price('x', null)).toMatchObject({ modelName: 'Medium', defects: 0, grade: null });
    expect(approve().disabled, 'a suggestion is no approval').toBe(true);
    press(fixture, 'Accept price');
    const decided = await vi.waitFor(() => http.expectOne('/api/draft-prices/x/decision'));
    expect(decided.request.body.price).toBe(2000);
    decided.flush(priceView(2000));
    await vi.waitFor(() => {
      fixture.detectChanges();
      expect(approve().disabled).toBe(false);
    });
    press(fixture, 'Approve');
    expect(http.expectOne('/api/batches/b1/drafts/x/approval').request.body).toEqual({
      proposals: ['MANUFACTURER Paiste', 'PRODUCT_LINE 2002', 'MODEL_NAME Medium', 'TYPE CRASH'],
      entered: { DIAMETER_INCHES: '20', WEIGHT_GRAMS: '2300' },
      weighed: true,
      label: null,
    });
  });

  it('fills in the best weight, which only has to be approved', async () => {
    await show(batch({ drafts: [draft('x')] }));
    await read('x', [...NAMED, found('DIAMETER_INCHES', '18')]);
    const asked = await vi.waitFor(() => {
      fixture.detectChanges();
      return http.expectOne('/api/weight-suggestions');
    });
    expect(asked.request.body).toEqual({
      manufacturer: 'Paiste',
      productLine: '2002',
      name: 'Crash',
      type: 'CRASH',
      diameterInches: '18',
      alloy: null,
    });
    expect(row('Weight').textContent).toContain('Looking for the weight');
    asked.flush({
      searched: true,
      estimate: {
        basis: 'PUBLISHED',
        lowest: 1330,
        likely: 1480,
        highest: 1630,
        marginPercent: 10,
        confidence: 'GOOD',
        contradictory: false,
        thickness: null,
        own: [],
        sources: [{ grams: 1480, url: 'https://maker.test/crash' }],
      },
    });
    await fixture.whenStable();
    fixture.detectChanges();
    expect(row('Weight').querySelector('input')!.value).toBe('1480');
    expect(row('Weight').textContent).toContain('± 10 %');
    // Nobody can say by mistake that an estimate was weighed.
    expect(row('Weight').querySelector('[type=checkbox]')).toBeNull();
    await price('x');
    press(fixture, 'Approve');
    expect(http.expectOne('/api/batches/b1/drafts/x/approval').request.body).toMatchObject({
      entered: { WEIGHT_GRAMS: '1480' },
      weighed: false,
    });
  });

  it('asks for no weight when one was read', async () => {
    await show(batch({ drafts: [draft('x')] }));
    await read('x', [
      ...NAMED,
      found('DIAMETER_INCHES', '18'),
      found('WEIGHT_GRAMS', '1510', { confidence: 'LOW' }),
    ]);
    await fixture.whenStable();
    http.expectNone('/api/weight-suggestions');
    expect(row('Weight').textContent).toContain('1510 g');
  });

  it('registers the label in the photos with the cymbal, once a doubt is settled', async () => {
    const code: FoundCode = {
      payload: 'FT-0123456789ABCDEF',
      status: 'NEW',
      labelId: null,
      cymbalId: null,
      cymbalName: null,
      photos: [],
      alsoIn: ['y'],
      unsure: false,
    };
    await show(batch({ drafts: [draft('x'), draft('y')] }));
    await read('x', [...NAMED, found('DIAMETER_INCHES', '18')], [code]);
    expect(pageOf(fixture).textContent).toContain(
      'The same QR code is also in the photos of cymbal 2.',
    );
    expect(approve().disabled).toBe(true);
    press(fixture, 'Yes, this QR belongs to this cymbal');
    expect(pageOf(fixture).textContent).toContain('Will be assigned on registration');
    await price('x');
    press(fixture, 'Approve');
    const request = http.expectOne('/api/batches/b1/drafts/x/approval');
    expect(request.request.body.label).toEqual({
      payload: 'FT-0123456789ABCDEF',
      scanned: false,
      checked: true,
    });

    // Somebody else was quicker. What is shown has to follow.
    request.flush({ detail: 'Taken' }, { status: 409, statusText: 'Conflict' });
    await answer(fixture, '/api/ingestions/x/labels', {
      searching: false,
      found: [{ ...code, status: 'ASSIGNED', cymbalId: 'c7', cymbalName: 'Paiste 2002' }],
    });
    expect(pageOf(fixture).querySelector('a[href="/cymbals/c7"]')).not.toBeNull();
    expect(approve().disabled).toBe(true);
    press(fixture, 'Register without a label');
    press(fixture, 'Approve');
    expect(http.expectOne('/api/batches/b1/drafts/x/approval').request.body.label).toEqual({
      payload: null,
      scanned: false,
      checked: false,
    });
  });

  it('sends a cymbal back with a note, and goes on with the next', async () => {
    await show(batch({ drafts: [draft('x'), draft('y')] }));
    await read('x', [...NAMED, found('FINISH', 'Dark')]);
    enter('DIAMETER_INCHES', '20');
    press(fixture, 'Leave out: Finish');
    press(fixture, 'Adjust with a note');
    pageOf(fixture).querySelector('textarea')!.value = 'It is a ride';
    press(fixture, 'Send, and go on with the next');
    const request = http.expectOne('/api/batches/b1/drafts/x/note');
    expect(request.request.body.note).toBe('It is a ride\nDiameter: 20\n✗ Finish: Dark');
    request.flush(null);
    await vi.waitFor(() => {
      fixture.detectChanges();
      expect(heading()).toBe('Cymbal 2');
    });
  });

  it('keeps photos that belong to nobody in sight', async () => {
    fixture = TestBed.createComponent(ScanQueue);
    fixture.componentRef.setInput('batch', batch({ drafts: [draft('x'), draft('y')] }));
    await answer(fixture, '/api/ingestions/b1/files', [
      { id: 'p9', fileName: 'p9.jpg', status: 'READY', links: { thumbnail: '/p9.webp' } },
    ]);
    expect(pageOf(fixture).textContent).toContain('Photos that belong to no cymbal yet: 1');
    press(fixture, 'Select p9.jpg');
    press(fixture, 'They show cymbal 2');
    expect(http.expectOne('/api/batches/b1/photos/move').request.body).toEqual({
      photos: ['p9'],
      draftId: 'y',
    });
  });
});

describe('ScanBatchPage', () => {
  it('asks again when an answer from before a change was still on its way', async () => {
    const fixture = TestBed.createComponent(ScanBatchPage);
    fixture.componentRef.setInput('id', 'b1');
    fixture.detectChanges();
    const early = http.expectOne('/api/batches/b1');
    fixture.componentInstance['refresh']();
    early.flush(batch({ status: 'GROUPING' }));
    await vi.waitFor(() => {
      fixture.detectChanges();
      http.expectOne('/api/batches/b1').flush(batch({ status: 'GROUPING' }));
    });
    fixture.detectChanges();
    http.expectNone('/api/batches/b1');
    fixture.destroy();
  });
});

describe('ScanIntake', () => {
  it('uploads the photos and starts the scan when the vault has prepared them', async () => {
    const photo = new File(['x'], 'bell.jpg', { type: 'image/jpeg' });
    TestBed.inject(PendingScan).put('b1', [photo]);
    const fixture = TestBed.createComponent(ScanIntake);
    fixture.componentRef.setInput('batch', batch({ status: 'COLLECTING' }));
    await answer(fixture, '/api/ingestions/b1/files', []);
    const upload = await vi.waitFor(() =>
      http.expectOne({ method: 'POST', url: '/api/batches/b1/files' }),
    );
    upload.flush({ id: 'f', uploadUrl: 'http://files/x', headers: {} });
    (await vi.waitFor(() => http.expectOne('http://files/x'))).flush('');
    http.expectNone('/api/batches/b1/scan');
    (await vi.waitFor(() => http.expectOne('/api/media/f/completion'))).flush(null);
    await answer(fixture, '/api/ingestions/b1/files', [
      { id: 'f', status: 'READY', fileName: 'bell.jpg', links: {} },
    ]);
    const busy = { status: 409, statusText: 'Conflict' };
    (await vi.waitFor(() => http.expectOne('/api/batches/b1/scan'))).flush(
      { code: 'files_not_ready' },
      busy,
    );
    (await vi.waitFor(() => http.expectOne('/api/batches/b1/scan'), 3000)).flush(null);
  });

  it('keeps the order of the photos, whichever arrives first', async () => {
    const photos = ['a', 'b'].map((name) => new File(['x'], name, { type: 'image/jpeg' }));
    TestBed.inject(PendingScan).put('b1', photos);
    const fixture = TestBed.createComponent(ScanIntake);
    fixture.componentRef.setInput('batch', batch({ status: 'COLLECTING' }));
    await answer(fixture, '/api/ingestions/b1/files', []);
    for (const request of http.match({ method: 'POST', url: '/api/batches/b1/files' })) {
      const name = request.request.body.fileName;
      request.flush({ id: name, uploadUrl: `http://files/${name}`, headers: {} });
    }
    const arrives = async (name: string) =>
      (await vi.waitFor(() => http.expectOne(`http://files/${name}`))).flush('');
    await arrives('b');
    await new Promise((resolve) => setTimeout(resolve));
    http.expectNone('/api/media/b/completion');

    await arrives('a');
    (await vi.waitFor(() => http.expectOne('/api/media/a/completion'))).flush({});
    await vi.waitFor(() => http.expectOne('/api/media/b/completion'));
  });

  it('leaves the start to the owner after a reload', async () => {
    const fixture = TestBed.createComponent(ScanIntake);
    fixture.componentRef.setInput('batch', batch({ status: 'COLLECTING' }));
    await answer(fixture, '/api/ingestions/b1/files', [
      { id: 'f', status: 'READY', fileName: 'bell.jpg', links: {} },
    ]);
    http.expectNone('/api/batches/b1/scan');
    press(fixture, 'Start the scan');
    await vi.waitFor(() => http.expectOne('/api/batches/b1/scan'));
  });
});

describe('a note before the scan', () => {
  const READY = [{ id: 'f', status: 'READY', fileName: 'bell.jpg', links: {} }];

  function type(fixture: ComponentFixture<unknown>, text: string): void {
    const field = pageOf(fixture).querySelector('textarea')!;
    field.dispatchEvent(new Event('focus'));
    field.value = text;
    field.dispatchEvent(new Event('input'));
    fixture.detectChanges();
  }

  it('holds the automatic start, and is saved before the scan begins', async () => {
    const photo = new File(['x'], 'bell.jpg', { type: 'image/jpeg' });
    TestBed.inject(PendingScan).put('b1', [photo]);
    const fixture = TestBed.createComponent(ScanIntake);
    fixture.componentRef.setInput('batch', batch({ status: 'COLLECTING' }));
    await answer(fixture, '/api/ingestions/b1/files', []);
    type(fixture, 'All from the seventies');
    (
      await vi.waitFor(() => http.expectOne({ method: 'POST', url: '/api/batches/b1/files' }))
    ).flush({ id: 'f', uploadUrl: 'http://files/x', headers: {} });
    (await vi.waitFor(() => http.expectOne('http://files/x'))).flush('');
    (await vi.waitFor(() => http.expectOne('/api/media/f/completion'))).flush(null);
    await answer(fixture, '/api/ingestions/b1/files', READY);
    await new Promise((resolve) => setTimeout(resolve, 20));
    http.expectNone('/api/batches/b1/note');
    http.expectNone('/api/batches/b1/scan');

    press(fixture, 'Start the scan');
    const saved = http.expectOne({ method: 'PUT', url: '/api/batches/b1/note' });
    expect(saved.request.body).toEqual({ note: 'All from the seventies' });
    http.expectNone('/api/batches/b1/scan');
    saved.flush(null);
    await vi.waitFor(() => http.expectOne('/api/batches/b1/scan'));
  });

  describe('spoken', () => {
    const stopTrack = vi.fn();
    let microphone: () => Promise<unknown>;

    class FakeRecorder {
      state = 'inactive';
      mimeType = 'audio/webm;codecs=opus';
      ondataavailable: ((event: { data: Blob }) => void) | null = null;
      onstop: (() => void) | null = null;
      start(): void {
        this.state = 'recording';
      }
      stop(): void {
        this.state = 'inactive';
        this.ondataavailable?.({ data: new Blob(['sound']) });
        this.onstop?.();
      }
    }

    beforeEach(() => {
      stopTrack.mockClear();
      microphone = async () => ({ getTracks: () => [{ stop: stopTrack }] });
      vi.stubGlobal('MediaRecorder', FakeRecorder);
      vi.stubGlobal('navigator', { mediaDevices: { getUserMedia: () => microphone() } });
    });
    afterEach(() => vi.unstubAllGlobals());

    function show(listens = true): ComponentFixture<ScanNote> {
      const fixture = TestBed.createComponent(ScanNote);
      fixture.componentRef.setInput('note', 'Bought together');
      fixture.componentRef.setInput('listens', listens);
      fixture.detectChanges();
      return fixture;
    }

    it('is added to what was typed, and the microphone is off again', async () => {
      const fixture = show();
      press(fixture, 'Speak the note');
      await vi.waitFor(() => {
        fixture.detectChanges();
        expect(pageOf(fixture).textContent).toContain('Listening');
      });
      expect(fixture.componentInstance.busy()).toBe(true);
      press(fixture, 'Stop recording');
      const request = await vi.waitFor(() => http.expectOne('/api/speech'));
      expect(request.request.body.type).toBe('audio/webm');
      expect(stopTrack).toHaveBeenCalled();
      request.flush({ text: 'All from the seventies' });
      await vi.waitFor(() => expect(fixture.componentInstance.busy()).toBe(false));
      expect(fixture.componentInstance.note()).toBe('Bought together\nAll from the seventies');
    });

    it('says when the microphone is blocked, and keeps the text', async () => {
      microphone = () => Promise.reject(new DOMException('No', 'NotAllowedError'));
      const fixture = show();
      press(fixture, 'Speak the note');
      await vi.waitFor(() => {
        fixture.detectChanges();
        expect(pageOf(fixture).textContent).toContain('The microphone is blocked');
      });
      expect(fixture.componentInstance.note()).toBe('Bought together');
      expect(fixture.componentInstance.busy()).toBe(false);
    });

    it('turns the microphone off when the page is left', async () => {
      const fixture = show();
      press(fixture, 'Speak the note');
      await vi.waitFor(() => {
        fixture.detectChanges();
        expect(pageOf(fixture).textContent).toContain('Listening');
      });
      fixture.destroy();
      expect(stopTrack).toHaveBeenCalled();
      http.expectNone('/api/speech');
    });

    it('is not offered where nobody can write it down', () => {
      expect(pageOf(show(false)).querySelector('button')).toBeNull();
    });
  });
});

describe('ChecklistPage', () => {
  it('says why each place was chosen, and what is not known about the weight', async () => {
    const fixture = TestBed.createComponent(ChecklistPage);
    fixture.componentRef.setInput('id', 'b1');
    await answer(
      fixture,
      '/api/storage/plans/b1',
      plan([
        planned('x', 1, 1, { cymbalId: 'c1' }),
        planned('y', 8, 0, { cymbalId: 'c2' }),
        planned('z', 3, 0, {
          cymbalId: 'c3',
          weightGrams: null,
          warnings: ['Its weight is unknown.'],
        }),
      ]),
    );
    await answer(fixture, '/api/storage/drawers', {
      drawers: [drawer(1, [standing('a', 14)]), drawer(2)],
    });
    const text = pageOf(fixture).textContent;
    expect(text).toContain('It has the column to itself.');
    expect(text).toContain('Its weight is unknown.');
    expect(pageOf(fixture).querySelectorAll('.cymbal.preview')).toHaveLength(3);
    expect(text).toContain('1 of unknown weight');
    expect(text).toContain('at least 4 kg');
    const loads = [...pageOf(fixture).querySelectorAll('.load')];
    expect(loads).toHaveLength(2);
    loads.forEach((each) => expect(each.textContent).not.toContain('load: Low'));
    expect(text).toContain('approximate limit, not verified');
  });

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
