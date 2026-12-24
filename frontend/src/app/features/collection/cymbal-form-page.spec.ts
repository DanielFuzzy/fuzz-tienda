import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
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

describe('CymbalFormPage', () => {
  let http: HttpTestingController;
  let fixture: ComponentFixture<CymbalFormPage>;
  let page: HTMLElement;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
    vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
    fixture = TestBed.createComponent(CymbalFormPage);
    page = fixture.nativeElement;
  });

  async function load(models: unknown[] = [MODEL]): Promise<void> {
    fixture.detectChanges();
    http.expectOne('/api/cymbal-models').flush(models);
    http.expectOne('/api/manufacturers').flush([{ id: 'f1', name: 'Paiste' }]);
    await vi.waitFor(() => {
      fixture.detectChanges();
      http.expectOne('/api/ingestions').flush({ analyst: { available: false }, drafts: [] });
    });
    await fixture.whenStable();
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

  it('registers with the first assessment and opens the new cymbal', async () => {
    await load();
    fill('#model', 'm1');
    fill('#weight', '1450');
    await click('Assess the condition now');
    fill('#assessed-grade', 'FAIR');
    await click('Add damage');
    fill('#defect-text-0', '2 cm at the edge');
    await click('Register cymbal');

    const request = http.expectOne('/api/cymbals');
    expect(request.request.body).toMatchObject({
      details: { modelId: 'm1', weightGrams: 1450, nickname: null },
      initialAssessment: {
        assessedOn: today(),
        grade: 'FAIR',
        defects: [{ type: 'CRACK', description: '2 cm at the edge' }],
      },
    });
    request.flush({ id: 'c1' });
    await vi.waitFor(() =>
      expect(TestBed.inject(Router).navigate).toHaveBeenCalledWith(['/cymbals', 'c1']),
    );
  });

  it('does not send anything without a model', async () => {
    await load();
    await click('Register cymbal');
    expect(page.querySelector('[role=alert]')?.textContent).toContain('Choose the model');
    http.expectNone('/api/cymbals');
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

    async function loadDraft(available: boolean, proposals: unknown[]): Promise<void> {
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
        analyst: { available, name: 'Claude (Anthropic)' },
        proposals,
      });
      await vi.waitFor(() => {
        fixture.detectChanges();
        http.expectOne('/api/ingestions/d1/files').flush([]);
      });
      await fixture.whenStable();
    }

    async function choose(label: string): Promise<void> {
      page.querySelector<HTMLButtonElement>(`button[aria-label="${label}"]`)!.click();
      await vi.waitFor(() => {
        fixture.detectChanges();
        http
          .match('/api/currencies')
          .forEach((request) => request.flush({ reporting: null, known: ['EUR'] }));
      });
      await fixture.whenStable();
    }

    it('says when suggestions are not set up, and works without them', async () => {
      await loadDraft(false, []);
      expect(page.textContent).toContain('Suggestions from AI are not set up');
      expect(page.textContent).not.toContain('Suggest details');
      fill('#model', 'm1');
      await click('Register cymbal');
      expect(http.expectOne('/api/ingestions/d1/confirmation').request.body).toMatchObject({
        details: { modelId: 'm1' },
        acquisition: null,
        decisions: [],
      });
    });

    it('fills in only what was chosen and reports every decision', async () => {
      await loadDraft(true, [
        suggestion('p1', 'MANUFACTURER', 'paiste'),
        suggestion('p2', 'PRODUCT_LINE', '2002'),
        suggestion('p3', 'MODEL_NAME', 'Crash'),
        suggestion('p4', 'DIAMETER_INCHES', '18'),
        suggestion('p5', 'FINISH', 'Brilliant'),
        suggestion('p6', 'DEFECT', 'CRACK'),
        suggestion('p7', 'PRICE', '250'),
        suggestion('p8', 'CURRENCY', 'EUR'),
        suggestion('p9', 'NOTES', 'Never looked at'),
      ]);
      const finish = page.querySelector<HTMLInputElement>('#finish')!;
      expect(finish.value).toBe('');

      await choose('Use Model paiste 2002 Crash 18″');
      await choose('Use Finish Brilliant');
      fill('#finish', 'Traditional');
      await choose('Ignore Possible damage Crack');
      await choose('Use Price 250');
      await choose('Use Currency EUR');
      await click('Register cymbal');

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

    it('offers to add a model that the catalog does not have', async () => {
      await loadDraft(true, [
        suggestion('p1', 'MANUFACTURER', 'Sabian'),
        suggestion('p2', 'PRODUCT_LINE', 'HHX'),
      ]);
      await choose('Use Model Sabian HHX');
      expect(page.querySelector<HTMLInputElement>('#model-new-manufacturer')?.value).toBe('Sabian');
      expect(page.querySelector<HTMLInputElement>('#model-line')?.value).toBe('HHX');
      http.expectNone({ method: 'POST', url: '/api/cymbal-models' });
    });
  });
});
