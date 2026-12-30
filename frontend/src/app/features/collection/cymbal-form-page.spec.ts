import { HttpResponse, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { PendingScan } from '../ingestion/pending-scan';
import { today } from './assessment-form';
import { CymbalFormPage } from './cymbal-form-page';

const MODEL = {
  id: 'm1',
  manufacturerId: 'f1',
  manufacturerName: 'Paiste',
  productLine: '2002',
  name: 'Crash',
  type: 'CRASH',
  diameterInches: 18,
  alloy: null,
  cymbalCount: 0,
};

const APPROVED = { kind: 'ACCEPTED', approved: 2000, decidedAt: '2026-12-29T10:00:00Z' };
const PRICE = {
  currency: 'MXN',
  suggestion: {
    price: 2000,
    lowest: 1800,
    highest: 2200,
    confidence: 'LOW',
    evidence: [],
    reasons: [],
  },
  approvedBefore: null,
  research: { available: true, searching: false, finishedAt: null, failed: false, found: 0 },
  cost: { total: null, complete: true, lines: [] },
  profit: null,
};

describe('CymbalFormPage', () => {
  let http: HttpTestingController;
  let fixture: ComponentFixture<CymbalFormPage>;
  let page: HTMLElement;
  /** Whether a test answers the search for a weight itself. */
  let weighing: boolean;
  /** What the owner decided about the price. */
  let approval: typeof APPROVED | null;

  beforeEach(() => {
    weighing = false;
    approval = APPROVED;
    TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
        provideHttpClient(
          withInterceptors([
            (request, next) =>
              request.url === '/api/weight-suggestions' && !weighing
                ? of(new HttpResponse({ body: { searched: true, estimate: null } }))
                : request.url.startsWith('/api/draft-prices/')
                  ? of(new HttpResponse({ body: { ...PRICE, decision: approval } }))
                  : next(request),
          ]),
        ),
        provideHttpClientTesting(),
      ],
    });
    http = TestBed.inject(HttpTestingController);
    vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
    fixture = TestBed.createComponent(CymbalFormPage);
    page = fixture.nativeElement;
  });

  async function load(models: unknown[] = [MODEL]): Promise<void> {
    fixture.componentRef.setInput('draft', 'd1');
    fixture.detectChanges();
    http.expectOne('/api/cymbal-models').flush(models);
    http.expectOne('/api/manufacturers').flush([{ id: 'f1', name: 'Paiste' }]);
    http.expectOne('/api/ingestions/d1').flush({
      id: 'd1',
      status: 'OPEN',
      form: null,
      email: null,
      proposals: [],
      analyst: { available: false, name: 'OpenAI', listens: true },
    });
    await vi.waitFor(() => {
      fixture.detectChanges();
      http.expectOne('/api/ingestions/d1/files').flush([]);
    });
    await fixture.whenStable();
  }

  /** Once the price is there, which takes a moment. */
  async function register(): Promise<void> {
    await vi.waitFor(() => {
      fixture.detectChanges();
      expect(page.textContent).toContain('Selling price approved');
    }, 3000);
    await click('Register cymbal');
  }

  function fill(selector: string, value: string): void {
    const field = page.querySelector<HTMLInputElement | HTMLSelectElement>(selector)!;
    field.value = value;
    field.dispatchEvent(new Event(field.tagName === 'SELECT' ? 'change' : 'input'));
  }

  async function click(label: string): Promise<void> {
    [...page.querySelectorAll('button')].find((b) => b.textContent.trim() === label)!.click();
    await fixture.whenStable();
  }

  const ESTIMATE = {
    basis: 'CALCULATED',
    lowest: 990,
    likely: 1430,
    highest: 1860,
    marginPercent: 30,
    confidence: 'LOW',
    contradictory: false,
    thickness: null,
    own: [],
    sources: [],
  };

  async function suggest(estimate: unknown, searched = true): Promise<void> {
    const asked = await vi.waitFor(() => {
      TestBed.tick();
      return http.expectOne('/api/weight-suggestions');
    });
    asked.flush({ searched, estimate });
    await fixture.whenStable();
  }

  it('fills in the weight by itself and says how accurate it is', async () => {
    weighing = true;
    await load([MODEL, { ...MODEL, id: 'm2', type: 'GONG' }]);
    fill('#model', 'm1');
    await suggest(ESTIMATE, false);
    expect(page.querySelector<HTMLInputElement>('#weight')!.value).toBe('1430');
    expect(page.querySelector<HTMLSelectElement>('#weight-source')!.value).toBe('ESTIMATED');
    expect(page.querySelector('cv-weight-reasons')!.textContent).toContain('± 30 %');
    expect(page.textContent).toContain('The web could not be searched just now.');

    // Another model takes the suggestion with it.
    fill('#model', 'm2');
    await suggest(null);
    expect(page.querySelector<HTMLInputElement>('#weight')!.value).toBe('');
    fill('#model', 'm1');
    await suggest(ESTIMATE);
    await register();
    expect(http.expectOne('/api/ingestions/d1/confirmation').request.body).toMatchObject({
      details: { weightGrams: 1430, weightSource: 'ESTIMATED' },
    });
  });

  it('never replaces a weight that the owner typed', async () => {
    weighing = true;
    await load();
    fill('#weight', '1500');
    fill('#model', 'm1');
    await suggest(ESTIMATE);
    expect(page.querySelector<HTMLInputElement>('#weight')!.value).toBe('1500');
    expect(page.querySelector('cv-weight-reasons')).toBeNull();
  });

  it('registers with the first assessment and goes on to finding a place', async () => {
    await load();
    fill('#model', 'm1');
    fill('#weight', '1450');
    fill('#weight-source', 'MEASURED');
    await click('Assess the condition now');
    fill('#assessed-grade', 'FAIR');
    await click('Add damage');
    fill('#defect-text-0', '2 cm at the edge');
    await register();

    const request = http.expectOne('/api/ingestions/d1/confirmation');
    expect(request.request.body).toMatchObject({
      details: { modelId: 'm1', weightGrams: 1450, weightSource: 'MEASURED', nickname: null },
      initialAssessment: {
        assessedOn: today(),
        grade: 'FAIR',
        defects: [{ type: 'CRACK', description: '2 cm at the edge' }],
      },
    });
    request.flush({ cymbalId: 'c1', listingId: null });
    await vi.waitFor(() =>
      expect(TestBed.inject(Router).navigate).toHaveBeenCalledWith(['/storage/place', 'c1'], {
        queryParams: { registered: 1 },
      }),
    );
  });

  it('registers a cymbal of a scan, and goes back to the others', async () => {
    fixture.componentRef.setInput('batch', 'b1');
    fixture.componentRef.setInput('draft', 's1');
    fixture.detectChanges();
    http.expectOne('/api/cymbal-models').flush([MODEL]);
    http.expectOne('/api/manufacturers').flush([{ id: 'f1', name: 'Paiste' }]);
    const drafts = ['s1', 's2'].map((id) => ({ id, status: 'OPEN', sheet: null }));
    http.expectOne('/api/batches/b1').flush({ id: 'b1', drafts });
    http.expectOne('/api/ingestions/s1').flush({
      id: 's1',
      status: 'OPEN',
      form: null,
      proposals: [],
      analyst: { available: false, name: 'OpenAI', listens: true },
    });
    await vi.waitFor(() => {
      fixture.detectChanges();
      http.expectOne('/api/ingestions/s1/files').flush([]);
    });
    await fixture.whenStable();
    expect(page.querySelector('h1')!.textContent).toContain('Cymbal 1 of 2');
    fill('#model', 'm1');
    await register();

    const sheet = await vi.waitFor(() => http.expectOne('/api/batches/b1/drafts/s1/sheet'));
    expect(sheet.request.body.confirmation).toMatchObject({ details: { modelId: 'm1' } });
    expect(JSON.parse(sheet.request.body.form).details.modelId).toBe('m1');
    sheet.flush(null);
    const registration = await vi.waitFor(() => http.expectOne('/api/batches/b1/registrations'));
    expect(registration.request.body).toEqual({ drafts: ['s1'] });
    registration.flush([{ draftId: 's1', cymbalId: 'c1', problem: null }]);
    await vi.waitFor(() =>
      expect(TestBed.inject(Router).navigate).toHaveBeenCalledWith(['/scan', 'b1']),
    );
    http.expectNone('/api/ingestions/s1/confirmation');
  });

  it('does not send anything without a model', async () => {
    await load();
    await click('Register cymbal');
    expect(page.querySelector('[role=alert]')?.textContent).toContain('Choose the model');
    http.expectNone('/api/ingestions/d1/confirmation');
  });

  it('does not register without an approved selling price', async () => {
    approval = null;
    await load();
    fill('#model', 'm1');
    await vi.waitFor(() => {
      fixture.detectChanges();
      expect(page.textContent).toContain('MX$2,000.00');
    }, 3000);
    await click('Register cymbal');
    expect(page.textContent).toContain('Approve a selling price first.');
    http.expectNone('/api/ingestions/d1/confirmation');

    approval = APPROVED;
    await click('Accept price');
    await register();
    http.expectOne('/api/ingestions/d1/confirmation');
  });

  it('does not store a new manufacturer twice when its model is rejected', async () => {
    await load([]);
    await click("Add a model that isn't listed");
    fill('#model-manufacturer', 'new');
    await fixture.whenStable();
    fill('#model-new-manufacturer', 'Sabian');
    fill('#model-line', 'HHX');
    fill('#model-name', 'Evolution');
    fill('#model-diameter', '20');

    await click('Add model');
    http.expectOne({ method: 'POST', url: '/api/manufacturers' }).flush({ id: 'f2' });
    const rejected = await vi.waitFor(() => http.expectOne('/api/cymbal-models'));
    rejected.flush({ detail: 'Not now' }, { status: 409, statusText: 'Conflict' });
    await vi.waitFor(async () => {
      await fixture.whenStable();
      expect(page.querySelector('[role=alert]')?.textContent).toContain('Not now');
    });

    await click('Add model');
    http.expectNone({ method: 'POST', url: '/api/manufacturers' });
    const retry = await vi.waitFor(() => http.expectOne('/api/cymbal-models'));
    expect(retry.request.body).toMatchObject({ manufacturerId: 'f2', diameterInches: 20 });
  });

  describe('with a draft', () => {
    const suggestion = (id: string, field: string, value: string) => ({
      id,
      field,
      value,
      confidence: 'HIGH',
      mediaId: null,
      evidence: `Seen ${value}`,
    });

    async function loadDraft(
      available: boolean,
      proposals: unknown[],
      form: string | null = null,
      files: unknown[] = [],
    ): Promise<void> {
      fixture.componentRef.setInput('draft', 'd1');
      fixture.detectChanges();
      http.expectOne('/api/cymbal-models').flush([MODEL]);
      http.expectOne('/api/manufacturers').flush([{ id: 'f1', name: 'Paiste' }]);
      http.expectOne('/api/ingestions/d1').flush({
        id: 'd1',
        status: proposals.length ? 'ANALYZED' : 'OPEN',
        text: null,
        failure: null,
        cymbalId: null,
        analyst: { available, name: 'OpenAI', listens: true },
        form,
        email: null,
        proposals,
      });
      await vi.waitFor(() => {
        fixture.detectChanges();
        http.expectOne({ method: 'GET', url: '/api/ingestions/d1/files' }).flush(files);
      });
      await settle();
    }

    async function choose(label: string): Promise<void> {
      page.querySelector<HTMLButtonElement>(`button[aria-label="${label}"]`)!.click();
      await settle();
    }

    /** Answers the currency list of the purchase section, which opens when it is filled in. */
    async function settle(): Promise<void> {
      for (let round = 0; round < 3; round++) {
        fixture.detectChanges();
        http
          .match('/api/currencies')
          .forEach((request) => request.flush({ reporting: null, known: ['EUR'] }));
        await fixture.whenStable();
      }
    }

    const value = (selector: string) => page.querySelector<HTMLInputElement>(selector)?.value;

    it('says when scanning is not set up, and works without them', async () => {
      await loadDraft(false, []);
      expect(page.textContent).toContain('Scanning is not set up yet');
      expect(page.textContent).not.toContain('Scan these files');
      fill('#model', 'm1');
      await register();
      expect(http.expectOne('/api/ingestions/d1/confirmation').request.body).toMatchObject({
        details: { modelId: 'm1' },
        acquisition: null,
        prepareListing: false,
        decisions: [],
      });
    });

    const proposals = [
      suggestion('p1', 'MANUFACTURER', 'paiste'),
      suggestion('p2', 'PRODUCT_LINE', '2002'),
      suggestion('p3', 'MODEL_NAME', 'Crash'),
      suggestion('p4', 'DIAMETER_INCHES', '18'),
      suggestion('p5', 'FINISH', 'Brilliant'),
      suggestion('p6', 'DEFECT', 'CRACK'),
      suggestion('p7', 'PRICE', '250'),
      suggestion('p8', 'CURRENCY', 'EUR'),
      { ...suggestion('p9', 'NOTES', 'Uncertain'), confidence: 'LOW' },
    ];

    it('fills in what is likely, and reports what the owner made of it', async () => {
      await loadDraft(true, proposals);
      expect(value('#model')).toBe('m1');
      expect(value('#finish')).toBe('Brilliant');
      expect(value('#acq-price')).toBe('250');
      expect(value('#notes')).toBe('');
      expect(page.querySelector('#assessed-grade')).toBeNull();
      http.expectNone({ method: 'POST', url: '/api/cymbals' });
      http.expectNone('/api/ingestions/d1/confirmation');

      fill('#finish', 'Traditional');
      await choose('Ignore Possible damage Crack');
      await register();

      expect(http.expectOne('/api/ingestions/d1/confirmation').request.body).toMatchObject({
        details: { modelId: 'm1', finish: 'Traditional', notes: null },
        initialAssessment: null,
        acquisition: { price: 250, currency: 'EUR' },
        decisions: [
          { proposalId: 'p1', finalValue: 'Paiste' },
          { proposalId: 'p2', finalValue: '2002' },
          { proposalId: 'p3', finalValue: 'Crash' },
          { proposalId: 'p4', finalValue: '18' },
          { proposalId: 'p5', finalValue: 'Traditional' },
          { proposalId: 'p6', finalValue: null },
          { proposalId: 'p7', finalValue: '250' },
          { proposalId: 'p8', finalValue: 'EUR' },
        ],
      });
    });

    it('registers what is still on its way, with its days and a listing', async () => {
      await loadDraft(true, [
        suggestion('p1', 'EXPECTED_FROM', '2099-01-03'),
        suggestion('p2', 'EXPECTED_BY', '2099-01-07'),
        suggestion('p3', 'TRACKING_NUMBER', 'JD01'),
      ]);
      expect(value('#delivery-by')).toBe('2099-01-07');
      fill('#model', 'm1');
      await register();
      const request = http.expectOne('/api/ingestions/d1/confirmation');
      expect(request.request.body).toMatchObject({
        acquisition: {
          delivery: {
            shipped: true,
            expectedFrom: '2099-01-03',
            expectedBy: '2099-01-07',
            carrier: null,
            trackingNumber: 'JD01',
          },
        },
        prepareListing: true,
        decisions: [
          { proposalId: 'p1', finalValue: '2099-01-03' },
          { proposalId: 'p2', finalValue: '2099-01-07' },
          { proposalId: 'p3', finalValue: 'JD01' },
        ],
      });
      request.flush({ cymbalId: 'c1', listingId: 'l1' });
      await vi.waitFor(() =>
        expect(TestBed.inject(Router).navigate).toHaveBeenCalledWith(['/sales', 'l1']),
      );
    });

    it('takes the rest at once when asked', async () => {
      await loadDraft(true, proposals);
      await click('Use the other 2 too');
      await settle();
      expect(value('#notes')).toBe('Uncertain');
      expect(value('#defect-type-0')).toBe('CRACK');
    });

    it('puts the order number into the notes of the purchase', async () => {
      await loadDraft(true, [suggestion('p1', 'ORDER_NUMBER', '14-12345-67890')]);
      expect(value('#acq-notes')).toBe('Order number: 14-12345-67890');
      fill('#model', 'm1');
      await register();
      expect(http.expectOne('/api/ingestions/d1/confirmation').request.body).toMatchObject({
        acquisition: { notes: 'Order number: 14-12345-67890' },
        decisions: [{ proposalId: 'p1', finalValue: '14-12345-67890' }],
      });
    });

    it('leaves sources that disagree to the owner', async () => {
      await loadDraft(true, [
        suggestion('p1', 'FINISH', 'Brilliant'),
        suggestion('p2', 'FINISH', 'Traditional'),
        suggestion('p3', 'SERIAL_NUMBER', '123'),
      ]);
      expect(value('#finish')).toBe('');
      expect(value('#serial')).toBe('123');
    });

    it('shows what was typed before, and does not fill it in again', async () => {
      const typed = {
        details: {
          modelId: 'm1',
          nickname: 'Old friend',
          serialNumber: '',
          weightGrams: null,
          productionYear: null,
          finish: 'Mine',
          markings: '',
          notes: '',
        },
        assessment: {
          assessedOn: '2026-01-02',
          grade: 'GOOD',
          defects: [{ type: 'DENT', description: 'Small' }],
          notes: '',
        },
        purchase: null,
        model: null,
        decided: { p5: 'used' },
      };
      await loadDraft(true, proposals, JSON.stringify(typed));
      expect(value('#nickname')).toBe('Old friend');
      expect(value('#finish')).toBe('Mine');
      expect(value('#assessed-grade')).toBe('GOOD');
      expect(value('#defect-text-0')).toBe('Small');
      expect(page.querySelector('#acq-price')).toBeNull();
    });

    it('does not replace what was typed while the scan was running', async () => {
      const typed = { details: { finish: 'Mine' }, decided: {} };
      await loadDraft(true, proposals, JSON.stringify(typed));
      expect(value('#finish')).toBe('Mine');
      expect(value('#acq-price')).toBe('250');
    });

    it('keeps what is typed', async () => {
      await loadDraft(true, []);
      fill('#nickname', 'Old friend');
      const request = await vi.waitFor(() => http.expectOne('/api/ingestions/d1/form'), 3000);
      expect(JSON.parse(request.request.body.form)).toMatchObject({
        details: { nickname: 'Old friend' },
        purchase: null,
      });
    });

    it('uploads the scanned photos and starts the analysis by itself', async () => {
      const photo = new File(['x'], 'bell.jpg', { type: 'image/jpeg' });
      TestBed.inject(PendingScan).put('d1', [photo]);
      await loadDraft(true, []);
      const upload = await vi.waitFor(() =>
        http.expectOne({ method: 'POST', url: '/api/ingestions/d1/files' }),
      );
      expect(upload.request.body).toMatchObject({ kind: 'PHOTO', fileName: 'bell.jpg' });
      upload.flush({ id: 'f', uploadUrl: 'http://files/x', headers: {} });
      (await vi.waitFor(() => http.expectOne('http://files/x'))).flush('');
      (await vi.waitFor(() => http.expectOne('/api/media/f/completion'))).flush(null);
      http.expectNone('/api/ingestions/d1/analysis');
      await vi.waitFor(() => {
        fixture.detectChanges();
        http
          .expectOne({ method: 'GET', url: '/api/ingestions/d1/files' })
          .flush([{ id: 'f', kind: 'PHOTO', status: 'READY', fileName: 'bell.jpg', links: {} }]);
      });
      await vi.waitFor(() => {
        fixture.detectChanges();
        http.expectOne('/api/ingestions/d1/analysis');
      });
    });

    it('offers to add a model that the catalog does not have', async () => {
      await loadDraft(true, [
        suggestion('p1', 'MANUFACTURER', 'Sabian'),
        suggestion('p2', 'PRODUCT_LINE', 'HHX'),
      ]);
      expect(value('#model-new-manufacturer')).toBe('Sabian');
      expect(value('#model-line')).toBe('HHX');
      http.expectNone({ method: 'POST', url: '/api/cymbal-models' });
    });
  });
});
