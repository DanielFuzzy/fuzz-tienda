import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { CymbalModel } from '../collection/collection.api';
import { DraftPriceView, Profit } from '../pricing/pricing.api';
import { FindProfit, modelIn } from './find-profit';
import { Offer } from './scout.api';

const model = (productLine: string, name: string, diameterInches = 18): CymbalModel => ({
  id: productLine + name,
  manufacturerId: 'z',
  manufacturerName: 'Zildjian',
  productLine,
  name,
  type: 'CRASH',
  diameterInches,
  alloy: null,
  cymbalCount: 1,
});

const OFFER = {
  id: 'o1',
  title: 'Zildjian A Custom Fast Crash 18" cymbal',
  quote: {
    totalInPesos: { amount: 1600, currency: 'MXN' },
    diameterInches: 18,
    type: 'CRASH',
    withoutShipping: false,
    auction: false,
  },
} as Offer;

const CYMBAL = {
  manufacturer: 'Zildjian',
  productLine: 'A Custom',
  modelName: 'Fast Crash',
  type: 'CRASH',
  diameterInches: 18,
  grade: null,
  defects: 0,
};

const price = (amount: number | null, searching = false): DraftPriceView => ({
  currency: 'MXN',
  suggestion: {
    id: 's1',
    market: 'MEXICO',
    suggestedAt: '2027-01-02T00:00:00Z',
    price: amount,
    lowest: amount && amount - 900,
    highest: amount && amount + 600,
    confidence: amount ? 'LOW' : null,
    evidence: [],
    reasons: amount ? ['ASKING_PRICES_COUNTED', 'COST_UNKNOWN'] : ['TOO_LITTLE_EVIDENCE'],
  },
  decision: null,
  approvedBefore: null,
  research: { available: true, searching, finishedAt: null, failed: false, found: 3 },
  cost: { total: null, complete: true, lines: [] },
  profit: null,
});

const profit = (amount: number): Profit => ({
  price: { amount, currency: 'MXN' },
  cost: 1600,
  gross: amount - 1600,
  marginPercent: 10,
  markupPercent: 10,
  sellingCosts: null,
  net: null,
  netMarginPercent: null,
  sellingCostsComplete: false,
});

describe('modelIn', () => {
  it('finds the model whose whole name and size are said, the most exact first', () => {
    const fast = model('A Custom', 'Fast Crash');
    const models = [model('A Custom', 'Crash'), fast, model('K', 'Fast Crash')];
    expect(modelIn(OFFER.title, 18, models)).toBe(fast);
    expect(modelIn(OFFER.title, 16, models)).toBeNull();
    expect(modelIn('Paiste 2002 18', 18, models)).toBeNull();
    expect(modelIn(null, null, models)).toBeNull();
  });

  it('does not choose between two that fit as well', () => {
    const title = 'Zildjian A Custom K Crash 18';
    expect(modelIn(title, 18, [model('A', 'Crash'), model('K', 'Crash')])).toBeNull();
  });
});

describe('FindProfit', () => {
  let http: HttpTestingController;
  let fixture: ComponentFixture<FindProfit>;
  let page: HTMLElement;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(FindProfit);
    fixture.componentRef.setInput('offer', OFFER);
    fixture.detectChanges();
    page = fixture.nativeElement;
  });

  afterEach(() => http.verify());

  async function open(known: object): Promise<void> {
    page.querySelector('button')!.click();
    fixture.detectChanges();
    (await vi.waitFor(() => http.expectOne('/api/draft-prices/o1'))).flush(known);
    (await vi.waitFor(() => http.expectOne('/api/cymbal-models'))).flush([
      model('A Custom', 'Fast Crash'),
    ]);
    await vi.waitFor(() => {
      fixture.detectChanges();
      expect(page.querySelector('.own, form')).not.toBeNull();
    });
  }

  async function profits(query: string, ...amounts: number[]): Promise<void> {
    const url = `/api/pricing/markets/MEXICO/profit?cost=1600&${query}`;
    (
      await vi.waitFor(() => {
        fixture.detectChanges();
        return http.expectOne((each) => each.urlWithParams === url);
      })
    ).flush({ profits: amounts.map(profit), lowestPrice: { amount: 2300, currency: 'MXN' } });
    await vi.waitFor(() => {
      fixture.detectChanges();
      expect(page.querySelector('.verdict')).not.toBeNull();
    });
  }

  it('asks for the cymbal first and sends nothing of the listing', async () => {
    await open({ cymbal: null, price: null });
    page.querySelector('form')!.dispatchEvent(new Event('submit'));
    const sent = http.expectOne({ method: 'PUT', url: '/api/draft-prices/o1' });
    expect(sent.request.body).toEqual({ ...CYMBAL, paid: null });
    sent.flush(price(2400));
    await profits('price=2400&price=1500&price=3000', 2400, 1500, 3000);

    expect(page.textContent).toContain(
      'You would earn about MX$800.00 if it sells for MX$2,400.00',
    );
    expect(page.textContent).toContain('but you would lose money at the low price');
    expect(page.textContent).toContain('it has to sell for at least MX$2,300.00');
    expect(page.textContent).toContain('Your costs of selling are not all entered');
    expect(page.textContent).not.toContain('What it cost is not known');
  });

  it('shows an earlier estimate again, and what another price would leave', async () => {
    await open({ cymbal: CYMBAL, price: price(2400) });
    await profits('price=2400&price=1500&price=3000', 2400, 1500, 3000);
    const own = page.querySelector<HTMLInputElement>('.own input')!;
    own.value = '1400';
    own.dispatchEvent(new Event('input'));
    await profits('price=1400', 1400);
    expect(page.querySelector('.verdict.loss')!.textContent).toContain('It would not pay');
  });

  it('invents no profit while nothing is known about the price', async () => {
    await open({ cymbal: CYMBAL, price: price(null) });
    expect(page.textContent).toContain('Not a single price was found');
    expect(page.querySelector('.verdict')).toBeNull();
  });
});
