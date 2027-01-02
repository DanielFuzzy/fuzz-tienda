import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { OwnPriceForm } from './own-price';
import { Offer } from './scout.api';

const OFFER = {
  id: 'o1',
  quote: {
    totalInPesos: { amount: 1600, currency: 'MXN' },
    type: 'CRASH',
    diameterInches: 18,
  },
} as unknown as Offer;
const CYMBAL = {
  manufacturer: 'Zildjian',
  productLine: 'A Custom',
  modelName: 'Crash',
  type: 'CRASH',
  diameterInches: 18,
};
const SOLD = {
  title: 'A Custom crash 18',
  price: 3000,
  currency: 'MXN',
  day: '2026-05-01',
  grade: null,
  likeness: 'SAME_MODEL',
  sold: true,
};

describe('OwnPriceForm', () => {
  let http: HttpTestingController;
  let fixture: ComponentFixture<OwnPriceForm>;
  let page: HTMLElement;

  function start(saved: object[]): void {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(OwnPriceForm);
    fixture.componentRef.setInput('offer', OFFER);
    fixture.detectChanges();
    page = fixture.nativeElement;
    http.expectOne('/api/own-prices').flush(saved);
  }

  afterEach(() => http.verify());

  const request = (method: string, url: string) =>
    vi.waitFor(() => {
      fixture.detectChanges();
      return http.expectOne((each) => each.method === method && each.urlWithParams === url);
    });
  const says = (text: string) =>
    vi.waitFor(() => {
      fixture.detectChanges();
      expect(page.textContent).toContain(text);
    });
  const profit = async (price: number) =>
    (await request('GET', `/api/pricing/markets/MEXICO/profit?cost=1600&price=${price}`)).flush({
      profits: [{ gross: price - 1600, net: null, sellingCostsComplete: false }],
    });

  it('offers the price of an earlier sale and keeps what the owner says, without an AI', async () => {
    start([]);
    page.querySelector('button')!.click();
    (await request('GET', '/api/draft-prices/o1')).flush({ cymbal: null, price: null });
    (await request('POST', '/api/marketwatch/opportunities/o1/reading')).flush({
      ...CYMBAL,
      type: null,
    });
    const query =
      'manufacturer=Zildjian&productLine=A%20Custom&modelName=Crash&type=CRASH&diameterInches=18';
    (await request('GET', `/api/own-prices/o1/similar?${query}`)).flush([SOLD]);
    await says('Same model');
    page.querySelector<HTMLElement>('.similar button')!.click();
    await profit(3000);
    await says('+MX$1,400');
    await says('without all your costs of selling');

    page.querySelector('form')!.dispatchEvent(new Event('submit'));
    const sent = await request('PUT', '/api/own-prices/o1');
    expect(sent.request.body).toEqual({ price: 3000, cymbal: CYMBAL });
    sent.flush({ id: 'o1', price: 3000, currency: 'MXN', setAt: '2027-01-02T10:00:00Z' });
    await says('Your selling price');
    expect(page.querySelector('.kept.gain')).not.toBeNull();
  });

  it('shows a saved price at once and lets it go, also when nothing can be read', async () => {
    start([{ id: 'o1', price: 1200, currency: 'MXN', setAt: '2027-01-02T10:00:00Z' }]);
    await profit(1200);
    await says('-MX$400');
    page.querySelector<HTMLElement>('.text-button')!.click();
    (await request('GET', '/api/draft-prices/o1')).flush({ cymbal: null, price: null });
    (await request('POST', '/api/marketwatch/opportunities/o1/reading')).flush(
      {},
      { status: 503, statusText: 'Unavailable' },
    );
    (await request('GET', '/api/own-prices/o1/similar?type=CRASH&diameterInches=18')).flush([]);
    await says('None of your sales is like this one yet.');
    const remove = [...page.querySelectorAll('button')].find((each) =>
      each.textContent!.includes('Remove my price'),
    )!;
    remove.click();
    (await request('DELETE', '/api/own-prices/o1')).flush(null);
    await says('Set my own price');
  });
});
