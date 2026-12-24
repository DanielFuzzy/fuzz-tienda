import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { ValuationForm } from './valuation-form';

describe('ValuationForm', () => {
  let http: HttpTestingController;
  let fixture: ComponentFixture<ValuationForm>;
  let page: HTMLElement;
  const saved = vi.fn();

  beforeEach(async () => {
    saved.mockReset();
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(ValuationForm);
    fixture.componentInstance.saved.subscribe(saved);
    page = fixture.nativeElement;
    fixture.detectChanges();
    http.expectOne('/api/currencies').flush({ reporting: 'EUR', known: ['EUR', 'USD'] });
    await fixture.whenStable();
  });

  async function enter(id: string, value: string): Promise<void> {
    const field = page.querySelector<HTMLInputElement>('#' + id)!;
    field.value = value;
    field.dispatchEvent(new Event(field instanceof HTMLSelectElement ? 'change' : 'input'));
    await fixture.whenStable();
  }

  async function click(label: string): Promise<void> {
    [...page.querySelectorAll('button')].find((b) => b.textContent.trim() === label)!.click();
    await fixture.whenStable();
  }

  it('needs an amount, and starts in the reporting currency', async () => {
    await click('Save estimate');
    expect(saved).not.toHaveBeenCalled();
    await enter('val-amount', '180');
    await click('Save estimate');
    expect(saved.mock.calls[0][0]).toMatchObject({
      amount: 180,
      currency: 'EUR',
      method: 'OWN_JUDGEMENT',
      listings: [],
    });
  });

  it('suggests from listings, but leaves the amount to the owner', async () => {
    await enter('val-method', 'COMPARABLE_LISTINGS');
    await click('Suggest an amount');
    http.expectNone('/api/valuations/estimate');
    expect(page.textContent).toContain('Describe the listing');

    await enter('val-title-0', '2002 Crash 18');
    await enter('val-price-0', '200');
    await enter('val-currency-0', 'USD');
    await click('Suggest an amount');
    const eur = (amount: number) => ({ amount, currency: 'EUR' });
    const request = http.expectOne('/api/valuations/estimate');
    expect(request.request.body).toMatchObject({
      currency: 'EUR',
      listings: [{ title: '2002 Crash 18', price: 200, currency: 'USD', url: null }],
    });
    request.flush({
      amount: eur(184.43),
      lowest: eur(184.43),
      highest: eur(184.43),
      used: 1,
      asked: 1,
      leftOut: 0,
    });
    await vi.waitFor(() => {
      fixture.detectChanges();
      expect(page.textContent).toContain('1 is an asking price');
    });
    expect(page.querySelector<HTMLInputElement>('#val-amount')!.value).toBe('');

    await click('Use this amount');
    await click('Save estimate');
    expect(saved.mock.calls[0][0]).toMatchObject({
      amount: 184.43,
      method: 'COMPARABLE_LISTINGS',
      listings: [{ kind: 'ASKED' }],
    });
  });

  it('keeps a currency that was chosen before the list has loaded', async () => {
    fixture = TestBed.createComponent(ValuationForm);
    fixture.componentInstance.saved.subscribe(saved);
    page = fixture.nativeElement;
    fixture.detectChanges();
    const late = http.expectOne('/api/currencies');
    for (const [id, value] of [
      ['val-amount', '180'],
      ['val-currency', 'EUR'],
    ]) {
      const field = page.querySelector<HTMLInputElement>('#' + id)!;
      field.value = value;
      field.dispatchEvent(new Event(field instanceof HTMLSelectElement ? 'change' : 'input'));
    }
    late.flush({ reporting: 'USD', known: ['EUR', 'USD'] });
    await fixture.whenStable();
    await click('Save estimate');
    expect(saved.mock.calls[0][0]).toMatchObject({ amount: 180, currency: 'EUR' });
  });
});
