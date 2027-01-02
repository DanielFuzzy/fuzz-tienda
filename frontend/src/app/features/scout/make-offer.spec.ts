import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { MakeOffer, amountsToOffer } from './make-offer';
import { Offer, Quote } from './scout.api';

const usd = (amount: number) => ({ amount, currency: 'USD' });
const mxn = (amount: number) => ({ amount, currency: 'MXN' });
const quote = (pesos: number, importTax: number) =>
  ({
    totalInPesos: mxn(pesos),
    importTax: usd(importTax),
    rates: { taxFreeUpTo: 50 },
  }) as Quote;
const OFFER = {
  id: 'o1',
  providerName: 'eBay',
  url: 'https://www.ebay.com/itm/1',
  hidden: false,
  availability: 'AVAILABLE',
  category: 'CYMBALS',
  price: usd(75),
  buyingFormats: ['FIXED_PRICE', 'BEST_OFFER'],
  state: 'NEW',
  proposal: null,
  reviewVersion: 3,
  quote: quote(2400, 12.75),
  setAside: null,
} as unknown as Offer;
const PATH = '/api/marketwatch/opportunities/o1';

describe('MakeOffer', () => {
  let http: HttpTestingController;
  let fixture: ComponentFixture<MakeOffer>;
  let changed: Offer[];

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
    changed = [];
  });

  async function show(offer: Offer): Promise<HTMLElement> {
    fixture = TestBed.createComponent(MakeOffer);
    fixture.componentRef.setInput('offer', offer);
    fixture.componentInstance.changed.subscribe((each) => changed.push(each));
    await fixture.whenStable();
    return fixture.nativeElement as HTMLElement;
  }

  async function press(page: HTMLElement, name: string): Promise<void> {
    const button = [...page.querySelectorAll<HTMLElement>('button, a')].find(
      (each) => each.textContent!.trim() === name,
    );
    expect(button, name).toBeDefined();
    button!.click();
    await settle();
  }

  async function settle(): Promise<void> {
    await new Promise((done) => setTimeout(done, 5));
    fixture.detectChanges();
  }

  it('suggests the amount without import tax, and otherwise a part of the price', () => {
    expect(amountsToOffer(OFFER)).toEqual([50, 60, 67]);
    expect(amountsToOffer({ ...OFFER, price: usd(300) })).toEqual([240, 270]);
    expect(amountsToOffer({ ...OFFER, price: usd(40) })).toEqual([32, 36]);
    expect(amountsToOffer({ ...OFFER, price: { amount: 90, currency: 'EUR' } })).toEqual([72, 81]);
  });

  it('appears only where the seller takes offers', async () => {
    for (const other of [
      { buyingFormats: ['FIXED_PRICE'] },
      { hidden: true },
      { availability: 'ENDED' },
      { price: null },
    ]) {
      const page = await show({ ...OFFER, ...other } as Offer);
      expect(page.textContent!.trim(), JSON.stringify(other)).toBe('');
    }
  });

  it('shows what the offer would cost and leave, and notes it only when told', async () => {
    const page = await show(OFFER);
    await press(page, 'Make an offer');
    http
      .expectOne('/api/draft-prices/o1')
      .flush({ cymbal: null, price: { suggestion: { price: 3000 } }, notes: false, speech: false });
    http.expectOne(`${PATH}/quote?price=50`).flush(quote(1600, 0));
    await settle();
    http
      .expectOne('/api/pricing/markets/MEXICO/profit?cost=1600&price=3000')
      .flush({ profits: [{ price: mxn(3000), gross: 1400, net: 1100 }] });
    await settle();

    const figures = [...page.querySelectorAll('dd')].map((each) => each.textContent!.trim());
    expect(figures.map((each) => each.replace(/[^\d,]/g, ''))).toEqual(['1,600', '800', '1,100']);
    expect(page.textContent).toContain('no Mexican import tax');
    expect(page.textContent).toContain('you have to buy it');
    const link = page.querySelector<HTMLAnchorElement>('a.go')!;
    expect(link.href).toBe('https://www.ebay.com/itm/1');
    expect(link.textContent).toContain('Copy $50 and open eBay');
    http.expectNone((request) => request.method !== 'GET');

    await press(page, 'I sent it');
    const sent = http.expectOne(`${PATH}/proposal`);
    expect(sent.request.body).toEqual({ version: 3, amount: 50 });
    sent.flush({ ...OFFER, state: 'CONTACTED' });
    await settle();
    expect(changed).toHaveLength(1);
  });

  it('refuses an amount that is no offer', async () => {
    const page = await show(OFFER);
    await press(page, 'Make an offer');
    const field = page.querySelector('input')!;
    for (const wrong of ['75', '0', '', '49.999']) {
      field.value = wrong;
      field.dispatchEvent(new Event('input'));
      await settle();
      expect(page.querySelector('a.go'), wrong).toBeNull();
      expect(page.textContent).toContain('Enter an amount below the asking price of $75.00.');
    }
  });

  it('keeps track of the answer, also after the content of eBay is gone', async () => {
    const waiting = { amount: usd(50), sentAt: '2027-01-02T10:00:00Z', answer: 'WAITING' as const };
    const offer = { ...OFFER, hidden: true, price: null, quote: null, buyingFormats: [] };
    const page = await show({ ...offer, proposal: { ...waiting, answeredAt: null } });
    expect(page.textContent).toContain('Your offer of $50 is waiting');
    await press(page, 'It was accepted');
    const sent = http.expectOne(`${PATH}/proposal/answer`);
    expect(sent.request.body).toEqual({ version: 3, accepted: true });
    sent.flush({
      ...offer,
      proposal: { ...waiting, answer: 'ACCEPTED', answeredAt: waiting.sentAt },
    });
    await settle();
    fixture.componentRef.setInput('offer', changed[0]);
    await settle();
    expect(page.querySelector('a.yes')!.getAttribute('href')).toBe('/imports/new?offer=o1');

    fixture.componentRef.setInput('offer', {
      ...OFFER,
      proposal: { ...waiting, answer: 'DECLINED', answeredAt: waiting.sentAt },
    });
    await settle();
    expect(page.textContent).toContain('Make another offer');
  });
});
