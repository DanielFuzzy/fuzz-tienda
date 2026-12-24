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
});
