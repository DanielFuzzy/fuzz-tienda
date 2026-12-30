import { provideHttpClient, withXhr } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { CymbalPrice } from './cymbal-price';
import { CymbalProfit } from './cymbal-profit';
import { MarketsPage } from './markets-page';
import { MarketRules, MarketSuggestions, Pricing, Profit, WaitingPrice } from './pricing.api';
import { WaitingPrices } from './waiting-prices';

const NONE = {
  feePercent: null,
  shipping: null,
  otherCosts: null,
  minimumProfit: null,
  minimumMarginPercent: null,
};
const RULES: MarketRules[] = [
  { market: 'MEXICO', ...NONE },
  { market: 'UNITED_STATES', ...NONE },
];
const PROFIT: Profit = {
  price: { amount: 1500, currency: 'MXN' },
  cost: 1000,
  gross: 500,
  marginPercent: 33.3,
  markupPercent: 50,
  sellingCosts: 150,
  net: 350,
  netMarginPercent: 23.3,
  sellingCostsComplete: false,
};
const PRICING: Pricing = {
  expenses: [
    {
      id: 'e1',
      spentOn: '2026-02-03',
      purpose: 'Polishing',
      amount: { amount: 200, currency: 'MXN' },
    },
  ],
  markets: [
    {
      market: 'MEXICO',
      currency: 'MXN',
      cost: {
        total: { amount: 1000, currency: 'MXN' },
        complete: false,
        lines: [
          {
            purpose: null,
            original: { amount: 40, currency: 'USD' },
            converted: { amount: 800, currency: 'MXN' },
            rate: 20,
            rateDate: '2026-01-02',
            rateSource: 'ECB',
          },
        ],
      },
      rules: { ...RULES[0], feePercent: 10 },
      asking: { amount: 1500, currency: 'MXN' },
      profit: PROFIT,
      lowestPrice: { amount: 1400, currency: 'MXN' },
    },
    {
      market: 'UNITED_STATES',
      currency: 'USD',
      cost: { total: null, complete: true, lines: [] },
      rules: RULES[1],
      asking: null,
      profit: null,
      lowestPrice: null,
    },
  ],
  sales: [],
};

describe('Profit', () => {
  let http: HttpTestingController;
  let page: HTMLElement;
  let fixture: ComponentFixture<unknown>;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(withXhr()), provideHttpClientTesting(), provideRouter([])],
    });
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  async function answer(url: string, body: unknown): Promise<void> {
    await vi.waitFor(() => {
      TestBed.tick();
      http.expectOne({ method: 'GET', url }).flush(body as object);
    });
  }

  function type(selector: string, value: string): void {
    const input = page.querySelector<HTMLInputElement>(selector)!;
    input.value = value;
    input.dispatchEvent(new Event('input'));
  }

  function submit(selector: string): void {
    page
      .querySelector(selector)!
      .closest('form')!
      .dispatchEvent(new Event('submit', { cancelable: true }));
  }

  function press(name: string): void {
    [...page.querySelectorAll('button')]
      .find((button) => button.textContent.trim() === name)!
      .click();
  }

  async function openProfit(): Promise<void> {
    fixture = TestBed.createComponent(CymbalProfit);
    fixture.componentRef.setInput('cymbalId', 'c1');
    page = fixture.nativeElement;
    fixture.detectChanges();
    await answer('/api/cymbals/c1/pricing', PRICING);
    await fixture.whenStable();
  }

  it('names margin and markup apart and says what is unknown', async () => {
    await openProfit();
    const [mexico, states] = page.querySelectorAll('[role=group]');
    const figures = mexico.querySelector('cv-profit-figures')!.textContent.replace(/\s+/g, ' ');
    expect(figures).toContain('Margin (part of the price)33.3%');
    expect(figures).toContain('Markup (added to the cost)50%');
    expect(figures).toContain('MX$350.00 (23.3%)');
    expect(figures).toContain('Some costs of selling are unknown');
    expect(figures).toContain('Shipping or taxes of the purchase are unknown');
    expect(mexico.textContent).toContain('Ask at least MX$1,400.00');
    expect(mexico.textContent).toContain('Unknown costs of selling are not in it.');
    expect(mexico.querySelector('details')!.textContent).toContain('1 USD =');
    expect(states.textContent).toContain('What it cost is not known');
    expect(states.querySelector('cv-profit-figures')).toBeNull();
  });

  it('tries another price without saving it, and shows a loss', async () => {
    await openProfit();
    type('#try-MEXICO', '900');
    submit('#try-MEXICO');
    http
      .expectOne('/api/cymbals/c1/pricing/MEXICO/profit?price=900')
      .flush({ ...PROFIT, price: { amount: 900, currency: 'MXN' }, gross: -100 });
    await vi.waitFor(() => {
      TestBed.tick();
      expect(page.textContent).toContain('If you sell it for MX$900.00:');
    });
    expect(page.querySelector('.loss')!.textContent).toContain('-MX$100.00');
  });

  it('records and removes an expense', async () => {
    await openProfit();
    press('Add an expense');
    await fixture.whenStable();
    type('#expense-purpose', ' Shipping bag ');
    type('#expense-amount', '80');
    type('#expense-day', '2026-02-04');
    submit('#expense-purpose');
    const saved = http.expectOne('/api/cymbals/c1/expenses');
    expect(saved.request.body).toEqual({
      purpose: 'Shipping bag',
      amount: 80,
      currency: 'MXN',
      spentOn: '2026-02-04',
    });
    saved.flush({ id: 'e2' });
    await answer('/api/cymbals/c1/pricing', PRICING);
    await fixture.whenStable();
    press('Remove');
    await fixture.whenStable();
    press('Remove expense');
    http.expectOne({ method: 'DELETE', url: '/api/expenses/e1' });
  });

  it('starts without targets and keeps empty apart from zero', async () => {
    fixture = TestBed.createComponent(MarketsPage);
    page = fixture.nativeElement;
    fixture.detectChanges();
    await answer('/api/pricing/markets', RULES);
    await fixture.whenStable();
    expect([...page.querySelectorAll('input')].every((input) => input.value === '')).toBe(true);
    type('#MEXICO-feePercent', '10');
    type('#MEXICO-shipping', '0');
    submit('#MEXICO-feePercent');
    const mexico = http.expectOne('/api/pricing/markets/MEXICO');
    expect(mexico.request.body).toEqual({ ...NONE, feePercent: 10, shipping: 0 });
    mexico.flush(null);
    await vi.waitFor(() => http.expectOne('/api/pricing/markets/UNITED_STATES').flush(null));
    await vi.waitFor(() => {
      TestBed.tick();
      expect(page.textContent).toContain('Saved.');
    });
  });

  const SUGGESTED: MarketSuggestions[] = [
    {
      market: 'MEXICO',
      currency: 'MXN',
      prices: [],
      suggestions: [
        {
          suggestion: {
            id: 's1',
            market: 'MEXICO',
            suggestedAt: '2026-02-03T10:00:00Z',
            price: 1200,
            lowest: 1000,
            highest: 1400,
            confidence: 'LOW',
            evidence: [
              {
                source: 'OWN_SALE',
                kind: 'SOLD',
                title: 'Meinl HCS Ride 20″',
                url: null,
                price: 1000,
                grade: 'GOOD',
                day: '2026-01-02',
                use: 'COUNTED',
              },
            ],
            reasons: ['FROM_SALES', 'DAMAGE_NOT_PRICED'],
          },
          decision: null,
        },
      ],
      research: { available: true, searching: false, finishedAt: null, failed: false, found: 0 },
    },
    { market: 'UNITED_STATES', currency: 'USD', prices: [], suggestions: [], research: null },
  ];

  async function openPrice(): Promise<Element> {
    fixture = TestBed.createComponent(CymbalPrice);
    fixture.componentRef.setInput('cymbalId', 'c1');
    page = fixture.nativeElement;
    fixture.detectChanges();
    await answer('/api/cymbals/c1/price-suggestions', SUGGESTED);
    await fixture.whenStable();
    return page.querySelector('[role=group]')!;
  }

  it('shows a suggestion with its range, reasons and evidence, and takes another price', async () => {
    const mexico = await openPrice();
    expect(mexico.textContent).toContain('MX$1,200.00');
    expect(mexico.textContent).toContain('Between MX$1,000.00 and MX$1,400.00.');
    expect(mexico.textContent).toContain('Little certainty');
    expect(mexico.textContent).toContain('nothing was taken off');
    expect(mexico.querySelector('details')!.textContent).toContain('Your sale');
    press('Change price');
    await fixture.whenStable();
    type('#other-MEXICO', '1300');
    submit('#other-MEXICO');
    const decided = http.expectOne('/api/price-suggestions/s1/decision');
    expect(decided.request.body).toEqual({ kind: 'CHANGED', price: 1300 });
    decided.flush(null);
    await answer('/api/cymbals/c1/price-suggestions', SUGGESTED);
  });

  it('enters a market price for the market it belongs to', async () => {
    await openPrice();
    [...page.querySelectorAll('button')]
      .filter((button) => button.textContent.includes('Enter a market price'))[1]
      .click();
    await fixture.whenStable();
    type('#market-price', '90');
    type('#market-title', 'Reverb');
    type('#market-day', '2026-02-01');
    submit('#market-price');
    expect(http.expectOne('/api/cymbals/c1/market-prices').request.body).toEqual({
      market: 'UNITED_STATES',
      kind: 'SOLD',
      title: 'Reverb',
      url: null,
      price: 90,
      grade: null,
      seenOn: '2026-02-01',
    });
  });

  it('keeps what is being entered while a price is suggested', async () => {
    await openPrice();
    press('Suggest again');
    await fixture.whenStable();
    press('Enter a market price');
    await fixture.whenStable();
    type('#market-title', 'Reverb');
    http.expectOne('/api/cymbals/c1/price-suggestions/MEXICO').flush({ id: 's2' });
    await answer('/api/cymbals/c1/price-suggestions', SUGGESTED);
    await fixture.whenStable();
    expect(page.querySelector<HTMLInputElement>('#market-title')!.value).toBe('Reverb');
  });

  it('searches the market in Mexico, and links what was found', async () => {
    const mexico = await openPrice();
    expect(mexico.textContent).not.toContain('Searched the web');
    press('Search the web for used prices');
    http.expectOne('/api/cymbals/c1/market-searches').flush(null);
    const research = { ...SUGGESTED[0].research!, finishedAt: '2026-02-03T10:00:00Z', found: 1 };
    const price = {
      id: 'p1',
      cymbalId: 'c1',
      origin: 'WEB_SIMILAR' as const,
      market: 'MEXICO' as const,
      kind: 'ASKED' as const,
      title: 'Ride usado',
      url: 'https://shop.mx/ride',
      price: 2100,
      grade: null,
      seenOn: '2026-02-03',
    };
    await answer('/api/cymbals/c1/price-suggestions', [
      { ...SUGGESTED[0], research, prices: [price] },
      SUGGESTED[1],
    ]);
    await fixture.whenStable();
    expect(page.textContent).toContain('prices found: 1.');
    expect(page.textContent).toContain('Similar cymbal, found on the web');
    expect(page.querySelector('a[href="https://shop.mx/ride"]')!.textContent).toBe('Ride usado');
  });

  const waiting = (cymbalId: string, id: string, price: number | null): WaitingPrice => ({
    cymbalId,
    cymbalName: `Cymbal ${cymbalId}`,
    currency: 'MXN',
    suggestion: {
      ...SUGGESTED[0].suggestions[0].suggestion,
      id,
      price,
      ...(price === null && {
        lowest: null,
        highest: null,
        confidence: null,
        reasons: ['TOO_LITTLE_EVIDENCE' as const],
      }),
    },
    searching: false,
  });

  it('offers the prices of new cymbals for approval, and says which have none', async () => {
    const created = TestBed.createComponent(WaitingPrices);
    created.componentRef.setInput('cymbals', ['c1', 'c2']);
    page = created.nativeElement;
    created.detectChanges();
    const all = [waiting('c1', 's1', 1200), waiting('c2', 's2', null), waiting('c9', 's9', 700)];
    await answer('/api/price-suggestions/waiting', all);
    await created.whenStable();
    expect(page.textContent).toContain('MX$1,200.00');
    expect(page.textContent).toContain('Little certainty');
    expect(page.textContent).toContain('Not enough evidence for a price.');
    expect(page.textContent).not.toContain('Cymbal c9');
    press('Accept price');
    const decided = http.expectOne('/api/price-suggestions/s1/decision');
    expect(decided.request.body).toEqual({ kind: 'ACCEPTED', price: null });
    decided.flush(null);
    await answer('/api/price-suggestions/waiting', all.slice(1));
    await vi.waitFor(async () => {
      await created.whenStable();
      expect(page.textContent).not.toContain('Cymbal c1');
    });
    expect(page.textContent).toContain('Cymbal c2');
  });

  it('says that the market is being searched for a new cymbal', async () => {
    const created = TestBed.createComponent(WaitingPrices);
    created.componentRef.setInput('cymbals', ['c2']);
    page = created.nativeElement;
    created.detectChanges();
    const dollars = { ...waiting('c2', 's3', null), currency: 'USD' };
    await answer('/api/price-suggestions/waiting', [
      dollars,
      { ...waiting('c2', 's2', null), searching: true },
    ]);
    await created.whenStable();
    expect(page.textContent).toContain('Searching the web for used prices in Mexico.');
    expect(page.querySelectorAll('li').length).toBe(1);
  });

  it('shows only prices that can be approved when nothing was just registered', async () => {
    const created = TestBed.createComponent(WaitingPrices);
    page = created.nativeElement;
    created.detectChanges();
    await answer('/api/price-suggestions/waiting', [waiting('c2', 's2', null)]);
    await created.whenStable();
    expect(page.querySelector('section')).toBeNull();
  });
});
