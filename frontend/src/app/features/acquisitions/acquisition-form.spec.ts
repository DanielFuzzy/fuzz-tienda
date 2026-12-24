import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { AcquisitionForm } from './acquisition-form';

describe('AcquisitionForm', () => {
  let http: HttpTestingController;
  let fixture: ComponentFixture<AcquisitionForm>;
  let page: HTMLElement;
  const saved = vi.fn();

  beforeEach(async () => {
    saved.mockReset();
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(AcquisitionForm);
    fixture.componentInstance.saved.subscribe(saved);
    page = fixture.nativeElement;
    fixture.detectChanges();
    http.expectOne('/api/currencies').flush({ reporting: null, known: ['DEM', 'EUR', 'USD'] });
    await fixture.whenStable();
  });

  function type(id: string, value: string): void {
    const field = page.querySelector<HTMLInputElement>('#' + id)!;
    field.value = value;
    field.dispatchEvent(new Event(field instanceof HTMLSelectElement ? 'change' : 'input'));
  }

  async function click(label: string): Promise<void> {
    [...page.querySelectorAll('button')].find((b) => b.textContent.trim() === label)!.click();
    await fixture.whenStable();
  }

  it('tells unknown amounts from free ones and insists on a currency', async () => {
    type('acq-price', '0');
    await click('Save acquisition');
    expect(saved).not.toHaveBeenCalled();
    expect(page.textContent).toContain('Choose the currency of the amounts');

    type('acq-currency', 'DEM');
    await click('Save acquisition');
    expect(saved.mock.calls[0][0]).toMatchObject({ price: 0, shipping: null, currency: 'DEM' });
  });

  it('fills in only what is still empty when it reads a page', async () => {
    type('acq-url', 'https://shop.example/crash');
    type('acq-seller', 'My friend');
    await click('Read the page');
    http.expectOne('/api/listings/preview').flush({
      source: 'ONLINE_RETAILER',
      title: 'Crash 18',
      price: 322,
      currency: 'USD',
      seller: 'Shop',
      condition: 'Used',
    });
    await vi.waitFor(() => {
      fixture.detectChanges();
      expect(page.textContent).toContain('Crash 18');
    });
    expect(saved).not.toHaveBeenCalled();
    await click('Save acquisition');
    expect(saved.mock.calls[0][0]).toMatchObject({
      source: 'ONLINE_RETAILER',
      price: 322,
      currency: 'USD',
      seller: 'My friend',
      advertisedCondition: 'Used',
    });
  });

  it('explains a page that refuses to be read and keeps the form', async () => {
    type('acq-url', 'https://market.example/1');
    await click('Read the page');
    http
      .expectOne('/api/listings/preview')
      .flush({ detail: 'Enter the details yourself' }, { status: 422, statusText: 'Refused' });
    await vi.waitFor(() => {
      fixture.detectChanges();
      expect(page.textContent).toContain('Enter the details yourself');
    });
  });

  it('keeps a currency that was chosen before the list has loaded', async () => {
    fixture = TestBed.createComponent(AcquisitionForm);
    fixture.componentInstance.saved.subscribe(saved);
    page = fixture.nativeElement;
    fixture.detectChanges();
    const late = http.expectOne('/api/currencies');
    for (const [id, value] of [
      ['acq-price', '180'],
      ['acq-currency', 'EUR'],
    ]) {
      const field = page.querySelector<HTMLInputElement>('#' + id)!;
      field.value = value;
      field.dispatchEvent(new Event(field instanceof HTMLSelectElement ? 'change' : 'input'));
    }
    late.flush({ reporting: 'USD', known: ['EUR', 'USD'] });
    await fixture.whenStable();
    await click('Save acquisition');
    expect(saved.mock.calls[0][0]).toMatchObject({ price: 180, currency: 'EUR' });
  });
});
