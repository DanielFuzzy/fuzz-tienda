import { provideHttpClient, withXhr } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { Cymbal, WeightEstimate } from './collection.api';
import { WeightEstimatePanel } from './weight-estimate';

const URL = '/api/cymbals/c1/weight-estimate';
const ESTIMATE: WeightEstimate = {
  basis: 'SAME_MODEL',
  lowest: 1350,
  likely: 1500,
  highest: 1650,
  marginPercent: 10,
  confidence: 'FAIR',
  contradictory: false,
  thickness: null,
  sources: [{ grams: 1490, url: 'https://www.maker.test/crash' }],
  own: [{ id: 'c2', name: 'Paiste 2002 Crash', diameterInches: 18, grams: 1500 }],
};

describe('The estimated weight', () => {
  let http: HttpTestingController;
  let fixture: ComponentFixture<WeightEstimatePanel>;
  let page: HTMLElement;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(withXhr()), provideHttpClientTesting(), provideRouter([])],
    });
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  async function show(cymbal: Partial<Cymbal>, estimate: WeightEstimate | null): Promise<void> {
    fixture = TestBed.createComponent(WeightEstimatePanel);
    fixture.componentRef.setInput('cymbal', {
      id: 'c1',
      weightGrams: null,
      weightSource: null,
      ...cymbal,
    });
    TestBed.tick();
    http.expectOne(URL).flush({ measuredGrams: null, estimate });
    await fixture.whenStable();
    page = fixture.nativeElement;
  }

  const save = () =>
    page.querySelector('form')!.dispatchEvent(new Event('submit', { cancelable: true }));

  it('shows a range with its reasons, and saves only what the owner accepts', async () => {
    await show({}, ESTIMATE);
    const adopted = vi.fn();
    fixture.componentInstance.adopted.subscribe(adopted);
    expect(page.textContent).toContain('about 1,500 g');
    expect(page.textContent).toContain('probably 1,350 to 1,650 g');
    expect(page.textContent).toContain('± 10 %');
    expect(page.textContent).toContain('Fair certainty');
    const [published, own] = page.querySelectorAll('li a');
    expect(published.textContent).toBe('maker.test');
    expect(own.getAttribute('href')).toBe('/cymbals/c2');
    const field = page.querySelector('input')!;
    expect(field.value).toBe('1500');

    field.value = '0';
    save();
    await fixture.whenStable();
    expect(page.querySelector('[role=alert]')!.textContent).toContain('from 1 to 100000');

    field.value = '1480';
    save();
    const request = http.expectOne(`${URL}/adoption`);
    expect(request.request.body).toEqual({ weightGrams: 1480 });
    request.flush(null);
    await vi.waitFor(() => expect(adopted).toHaveBeenCalled());
  });

  it('only compares when the cymbal was weighed', async () => {
    await show({ weightGrams: 1600, weightSource: 'MEASURED' }, ESTIMATE);
    expect(page.textContent).toContain(
      'about 1,500 g. The scale says 1,600 g, a difference of 6 %',
    );
    expect(page.querySelector('form')).toBeNull();
  });

  it('warns about weights that contradict each other', async () => {
    await show({}, { ...ESTIMATE, confidence: 'LOW', contradictory: true });
    expect(page.textContent).toContain('lie far apart');
  });

  it('offers nothing that was already accepted, and says when it does not know', async () => {
    await show({ weightGrams: 1500, weightSource: 'ESTIMATED' }, ESTIMATE);
    expect(page.querySelector('form')).toBeNull();
    // A calculation doesn't replace what a search found at the registration.
    await show(
      { weightGrams: 1400, weightSource: 'ESTIMATED' },
      { ...ESTIMATE, basis: 'CALCULATED' },
    );
    expect(page.querySelector('form')).toBeNull();
    await show({ weightGrams: 1400, weightSource: 'ESTIMATED' }, ESTIMATE);
    expect(page.querySelector('form')).not.toBeNull();
    await show({}, null);
    expect(page.textContent).toContain('too little to go by');
    await show({ weightGrams: 1600, weightSource: 'MEASURED' }, null);
    expect(page.textContent!.trim()).toBe('');
  });
});
