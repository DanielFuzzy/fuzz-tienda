import { provideHttpClient } from '@angular/common/http';
import {
  HttpTestingController,
  TestRequest,
  provideHttpClientTesting,
} from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { CymbalModel } from '../collection/collection.api';
import { DraftPriceView, Profit } from '../pricing/pricing.api';
import { FindProfit, modelIn } from './find-profit';
import { CymbalReading, Offer } from './scout.api';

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

const READING: CymbalReading = {
  manufacturer: 'Zildjian',
  productLine: 'A Custom',
  modelName: 'Fast Crash',
  type: 'CRASH',
  diameterInches: 18,
  grade: null,
  damage: [],
  several: false,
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

  async function open(known: object, read?: Partial<CymbalReading>): Promise<void> {
    page.querySelector('button')!.click();
    fixture.detectChanges();
    http.expectOne('/api/draft-prices/o1').flush({ notes: true, speech: false, ...known });
    (await vi.waitFor(() => http.expectOne('/api/cymbal-models'))).flush([]);
    if (read) {
      const url = '/api/marketwatch/opportunities/o1/reading';
      (await vi.waitFor(() => http.expectOne(url))).flush({ ...READING, ...read });
    }
  }

  async function settled(selector: string): Promise<void> {
    await vi.waitFor(() => {
      fixture.detectChanges();
      expect(page.querySelector(selector)).not.toBeNull();
    });
  }

  function put(): Promise<TestRequest> {
    return vi.waitFor(() => http.expectOne({ method: 'PUT', url: '/api/draft-prices/o1' }));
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

  it('reads the listing and goes on by itself', async () => {
    await open({ cymbal: null, price: null }, { damage: ['crack'] });
    const sent = await put();
    expect(sent.request.body).toEqual({ ...CYMBAL, defects: 1, paid: null });
    sent.flush(price(2400));
    await profits('price=2400&price=1500&price=3000', 2400, 1500, 3000);

    expect(page.querySelector('.verdict.unsure')!.textContent).toMatch(
      /It depends on the price you get\s*\+MX\$800\s*if it sells for MX\$2,400/,
    );
    const bars = [...page.querySelectorAll('.bars li')].map((each) => each.textContent);
    expect(bars.map((each) => /[+-]MX\$[\d,]+/.exec(each)?.[0])).toEqual([
      '-MX$100',
      '+MX$800',
      '+MX$1,400',
    ]);
    // 100 of the longest bar, which is the high price of 3,000.
    const lost = page.querySelector<HTMLElement>('.bars .lost')!;
    expect(parseFloat(lost.style.width)).toBeCloseTo(3.33, 1);
    expect(page.textContent).toContain('it has to sell for at least MX$2,300.00');
    expect(page.textContent).toContain('Your costs of selling are not all entered');
    expect(page.textContent).not.toContain('What it cost is not known');
    expect(page.textContent).toContain('The seller mentions damage:');
  });

  it('shows an earlier estimate again, and what another price would leave', async () => {
    await open({ cymbal: CYMBAL, price: price(2400) });
    await profits('price=2400&price=1500&price=3000', 2400, 1500, 3000);
    const own = page.querySelector<HTMLInputElement>('.own input')!;
    own.value = '1400';
    own.dispatchEvent(new Event('input'));
    await profits('price=1400', 1400);
    expect(page.querySelector('.verdict.loss')!.textContent).toContain('You would lose money');
  });

  it('asks only for what the listing leaves open, and takes a note for it', async () => {
    await open({ cymbal: null, price: null }, { productLine: null });
    await settled('[name=productLine]');
    expect(page.querySelector<HTMLInputElement>('[name=modelName]')!.value).toBe('Fast Crash');
    expect(page.querySelector<HTMLInputElement>('[name=productLine]')!.value).toBe('');

    const note = page.querySelector('textarea')!;
    note.value = 'Es un A Custom';
    note.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    page.querySelector('.say')!.dispatchEvent(new Event('submit'));
    const told = http.expectOne('/api/draft-prices/o1/notes');
    expect(told.request.body).toEqual({ ...CYMBAL, productLine: null, note: 'Es un A Custom' });
    told.flush(CYMBAL);
    (await put()).flush(price(2400));
    await profits('price=2400&price=1500&price=3000', 2400, 1500, 3000);
    expect(page.textContent).toContain('Zildjian A Custom Fast Crash 18');
  });

  it('searches for nothing by itself when several cymbals are offered', async () => {
    await open({ cymbal: null, price: null }, { several: true });
    await settled('form');
    expect(page.textContent).toContain('more than one cymbal');
  });

  it('invents no profit while nothing is known about the price', async () => {
    await open({ cymbal: CYMBAL, price: price(null) });
    await settled('.own');
    expect(page.textContent).toContain('Not a single price was found');
    expect(page.querySelector('.verdict')).toBeNull();
  });
});
