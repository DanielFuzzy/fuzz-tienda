import { provideHttpClient } from '@angular/common/http';
import {
  HttpTestingController,
  TestRequest,
  provideHttpClientTesting,
} from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { DraftPrice } from './draft-price';
import { DraftPriceView, PricedCymbal, Profit } from './pricing.api';

const CYMBAL: PricedCymbal = {
  manufacturer: 'Paiste',
  productLine: '2002',
  modelName: 'Crash',
  type: 'CRASH',
  diameterInches: 18,
  grade: 'GOOD',
  defects: 0,
  paid: null,
};
const profit = (price: number): Profit => ({
  price: { amount: price, currency: 'MXN' },
  cost: 1000,
  gross: price - 1000,
  marginPercent: ((price - 1000) / price) * 100,
  markupPercent: (price - 1000) / 10,
  sellingCosts: null,
  net: null,
  netMarginPercent: null,
  sellingCostsComplete: false,
});

function view(
  price: number | null,
  approved?: number | null,
  more: Partial<DraftPriceView> = {},
): DraftPriceView {
  const known = price !== null;
  return {
    currency: 'MXN',
    suggestion: {
      id: 's1',
      market: 'MEXICO',
      suggestedAt: '2026-12-29T10:00:00Z',
      price,
      lowest: known ? price - 200 : null,
      highest: known ? price + 200 : null,
      confidence: known ? 'LOW' : null,
      evidence: known
        ? [
            {
              source: 'WEB',
              kind: 'ASKED',
              title: 'Platillo Paiste',
              url: 'https://shop.mx/1',
              price,
              grade: 'GOOD',
              offered: 'Paiste 2002 Crash 18',
              place: 'Puebla',
              day: '2026-12-29',
              use: 'COUNTED',
            },
          ]
        : [],
      reasons: [known ? 'ASKING_PRICES_COUNTED' : 'TOO_LITTLE_EVIDENCE'],
    },
    decision:
      approved === undefined
        ? null
        : {
            kind: approved === null ? 'REJECTED' : approved === price ? 'ACCEPTED' : 'CHANGED',
            approved,
            decidedAt: '2026-12-29T10:01:00Z',
          },
    approvedBefore: null,
    research: {
      available: true,
      searching: false,
      finishedAt: '2026-12-29T10:00:00Z',
      failed: false,
      found: known ? 1 : 0,
    },
    cost: { total: null, complete: true, lines: [] },
    profit: null,
    ...more,
  };
}

describe('DraftPrice', () => {
  let http: HttpTestingController;
  let fixture: ComponentFixture<DraftPrice>;
  let page: HTMLElement;

  beforeEach(() => {
    vi.useFakeTimers();
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(DraftPrice);
    fixture.componentRef.setInput('draft', 'd1');
    page = fixture.nativeElement;
  });
  afterEach(() => vi.useRealTimers());

  async function pass(milliseconds = 0): Promise<void> {
    fixture.detectChanges();
    await vi.advanceTimersByTimeAsync(milliseconds);
    fixture.detectChanges();
  }

  async function describeAs(cymbal: PricedCymbal | null, typing = false): Promise<void> {
    fixture.componentRef.setInput('cymbal', cymbal);
    fixture.componentRef.setInput('typing', typing);
    await pass();
  }

  async function reply(request: TestRequest, body: DraftPriceView): Promise<void> {
    request.flush(body);
    await pass();
  }

  const asked = () => http.expectOne({ method: 'PUT', url: '/api/draft-prices/d1' });
  const input = () => page.querySelector('input')!;
  const text = () => page.textContent.replace(/\s+/g, ' ');

  async function press(label: string): Promise<void> {
    const found = [...page.querySelectorAll('button')].find((b) => b.textContent.trim() === label);
    expect(found, label).toBeDefined();
    found!.click();
    await pass();
  }

  async function type(value: string): Promise<void> {
    input().value = value;
    input().dispatchEvent(new Event('input'));
    await pass();
  }

  it('fills in the suggested price with its evidence, which is no approval', async () => {
    await describeAs(CYMBAL);
    const request = asked();
    expect(request.request.body).toEqual(CYMBAL);
    await reply(request, view(2000));
    expect(input().value).toBe('2000');
    expect(text()).toContain('MX$1,800.00');
    expect(text()).toContain('MX$2,200.00');
    expect(text()).toContain('Little certainty');
    expect(text()).toContain('Offered as: Paiste 2002 Crash 18');
    expect(text()).toContain('Puebla');
    expect(page.querySelector('a')!.href).toBe('https://shop.mx/1');
    expect(text()).toContain('What it cost is not known, so the profit is not known either.');
    expect(fixture.componentInstance.approved()).toBeNull();

    await press('Accept price');
    const decided = http.expectOne('/api/draft-prices/d1/decision');
    expect(decided.request.body).toEqual({ cymbal: CYMBAL, price: 2000 });
    await reply(decided, view(2000, 2000));
    expect(fixture.componentInstance.approved()).toBe(2000);
    expect(text()).toContain('Selling price approved: MX$2,000.00');
  });

  it('asks for a model once the owner has stopped typing', async () => {
    await describeAs(null);
    http.expectNone('/api/draft-prices/d1');
    expect(text()).toContain('The price is researched as soon as');
    await describeAs({ ...CYMBAL, diameterInches: 14 }, true);
    await pass(500);
    await describeAs(CYMBAL, true);
    await pass(1000);
    http.expectNone('/api/draft-prices/d1');
    await pass(200);
    expect(asked().request.body.diameterInches).toBe(18);
  });

  it('follows a search, and keeps what is typed in the meantime', async () => {
    await describeAs(CYMBAL);
    const searching = { ...view(null).research, searching: true, finishedAt: null };
    await reply(asked(), view(null, undefined, { research: searching }));
    expect(text()).toContain('Searching the web for used prices in Mexico.');
    expect(text()).not.toContain('Not a single price was found');
    await type('1500');
    await pass(4000);
    await reply(asked(), view(2000));
    expect(input().value).toBe('1500');
    await pass(10_000);
    http.expectNone('/api/draft-prices/d1');
    await press('Save my price');
    const decided = http.expectOne('/api/draft-prices/d1/decision');
    expect(decided.request.body.price).toBe(1500);
    await reply(decided, view(2000, 1500));
    expect(fixture.componentInstance.approved()).toBe(1500);
  });

  it('needs another approval for another condition, but not for another cost', async () => {
    await describeAs(CYMBAL);
    await reply(asked(), view(2000, 2000));
    const paid = {
      acquiredOn: null,
      currency: 'MXN',
      price: 1000,
      shipping: null,
      feesAndTaxes: null,
    };
    await describeAs({ ...CYMBAL, paid });
    expect(fixture.componentInstance.approved()).toBe(2000);
    await reply(asked(), view(2000, 2000));

    await describeAs({ ...CYMBAL, grade: 'POOR', defects: 1 });
    expect(fixture.componentInstance.approved()).toBeNull();
    await reply(asked(), view(1200, undefined, { approvedBefore: 2000 }));
    expect(fixture.componentInstance.approved()).toBeNull();
    expect(text()).toContain('You approved MX$2,000.00 before.');
    expect(input().value).toBe('1200');
  });

  it('shows what is left of the price in the field', async () => {
    await describeAs(CYMBAL);
    const cost = { total: { amount: 1000, currency: 'MXN' }, complete: true, lines: [] };
    await reply(asked(), view(2000, undefined, { cost, profit: profit(2000) }));
    expect(text()).toContain('It cost you MX$1,000.00.');
    expect(text()).toContain('50%');
    expect(text()).toContain('100%');
    await type('4000');
    expect(text()).not.toContain('100%');
    await pass(400);
    http.expectOne('/api/draft-prices/d1/profit?price=4000').flush({ profit: profit(4000) });
    await pass();
    expect(text()).toContain('75%');
    expect(text()).toContain('300%');
  });

  it('says when nothing was found, and leaves the price to the owner', async () => {
    await describeAs(CYMBAL);
    await reply(
      asked(),
      view(null, undefined, { research: { ...view(null).research, failed: true } }),
    );
    expect(text()).toContain('The web could not be searched.');
    expect(text()).toContain('Not a single price was found');
    expect(input().value).toBe('');
    expect(page.querySelector<HTMLButtonElement>('form button')!.disabled).toBe(true);
    await type('1800');
    await press('Save my price');
    http.expectOne('/api/draft-prices/d1/decision');
  });

  it('rejects a price, and searches again only when asked', async () => {
    await describeAs(CYMBAL);
    await reply(asked(), view(2000));
    await press('Reject price');
    const decided = http.expectOne('/api/draft-prices/d1/decision');
    expect(decided.request.body.price).toBeNull();
    await reply(decided, view(2000, null));
    expect(fixture.componentInstance.approved()).toBeNull();
    expect(input().value).toBe('');
    expect(text()).toContain('You rejected the suggested price.');

    await press('Search the web again');
    http.expectOne('/api/draft-prices/d1/searches').flush(null);
    await pass();
    await reply(asked(), view(2000, null));
  });

  it('can be tried again when the vault did not answer', async () => {
    await describeAs(CYMBAL);
    asked().flush({ detail: 'Not now' }, { status: 422, statusText: 'No' });
    await pass();
    expect(page.querySelector('[role=alert]')!.textContent).toContain('Not now');
    await press('Try again');
    await reply(asked(), view(2000));
    expect(page.querySelector('[role=alert]')).toBeNull();
  });

  it('shows how a price came from that of a new one', async () => {
    const made = view(2800).suggestion;
    await describeAs(CYMBAL);
    await reply(
      asked(),
      view(2800, undefined, {
        suggestion: {
          ...made,
          reasons: ['PART_OF_NEW_PRICE'],
          inputs: { usedPercent: 70 },
          evidence: [{ ...made.evidence[0], kind: 'NEW', price: 4000, use: 'PART_OF_NEW' }],
        },
      }),
    );
    expect(text()).toContain('calculated from what a new one costs');
    expect(text()).toContain('A used one is worth 70% of that.');
    expect(text()).toContain('Counted: 1.');
  });
});
