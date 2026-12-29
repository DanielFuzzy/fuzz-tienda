import { provideHttpClient, withXhr } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { CymbalProfit } from './cymbal-profit';
import { MarketsPage } from './markets-page';
import { MarketRules, Pricing, Profit } from './pricing.api';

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
});
