import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { Offer, Overview, Provider, Quote, SearchDefinition } from './scout.api';
import { ScoutPage } from './scout-page';
import { SearchForm } from './search-form';
import { FindPage } from './find-page';
import { EXAMPLE, QuotePage } from './quote-page';
import { checks, limits, steps } from './quote-steps';

const EBAY: Provider = {
  key: 'ebay',
  name: 'eBay',
  environment: 'sandbox',
  status: 'NOT_CONFIGURED',
  missingSettings: ['CYMBAL_EBAY_CLIENT_ID', 'CYMBAL_EBAY_CLIENT_SECRET'],
  marketplaces: [{ id: 'EBAY_US', name: 'eBay United States', currency: 'USD', country: 'US' }],
  capabilities: ['SEARCH', 'ITEM_DETAILS'],
  settings: [{ key: 'categoryId', label: 'eBay category number', hint: 'Optional.' }],
  policy: {
    freshnessMinutes: 360,
    keepsHistory: false,
    retentionDays: 7,
    allowsAi: false,
    allowsPricing: false,
    attribution: 'eBay',
    notes: null,
  },
  dailyCalls: 4000,
  callsToday: 12,
  pagesPerRun: 2,
  subscriptions: 1,
  lastExecution: null,
};

const OFFER: Offer = {
  id: 'o1',
  provider: 'ebay',
  providerName: 'eBay',
  attribution: 'eBay',
  marketplace: 'EBAY_US',
  externalId: 'v1|1|0',
  url: 'https://www.ebay.com/itm/1',
  hidden: false,
  removed: false,
  title: 'Zildjian K Custom Dark Crash 18',
  imageUrl: 'https://i.ebayimg.com/1.jpg',
  category: 'CYMBALS',
  condition: 'USED',
  conditionText: 'Used',
  price: { amount: 189.99, currency: 'USD' },
  shipping: { amount: 35, currency: 'USD' },
  buyingFormats: ['FIXED_PRICE'],
  itemCountry: 'US',
  listedAt: null,
  endsAt: null,
  availability: 'AVAILABLE',
  firstSeenAt: '2026-12-30T10:00:00Z',
  lastSeenAt: '2026-12-30T10:00:00Z',
  lastCheckedAt: '2026-12-30T10:00:00Z',
  freshUntil: '2026-12-30T16:00:00Z',
  canRefresh: true,
  state: 'NEW',
  note: null,
  verdict: null,
  proposal: null,
  reviewVersion: 2,
  quote: null,
  setAside: null,
};

const QUOTE: Quote = {
  status: 'QUOTED',
  total: { amount: 302.44, currency: 'USD' },
  totalInPesos: { amount: 5443.92, currency: 'MXN' },
  pesoRateDate: '2027-01-02',
  price: { amount: 200, currency: 'USD' },
  shipping: { amount: 25, currency: 'USD' },
  salesTax: { amount: 18.56, currency: 'USD' },
  fee: { amount: 18, currency: 'USD' },
  importTax: { amount: 38, currency: 'USD' },
  iva: { amount: 2.88, currency: 'USD' },
  importTaxPercent: 19,
  salesTaxPercent: 8.25,
  withoutShipping: false,
  original: null,
  originalRateDate: null,
  diameterInches: 20,
  diameterFrom: 'TITLE',
  type: 'RIDE',
  typeFrom: 'TITLE',
  pair: false,
  grams: 2500,
  gramsFrom: 'ESTIMATE',
  box: { length: 55.8, width: 55.8, height: 8 },
  boxFrom: 'DIAMETER',
  volumetricKilos: 4.98,
  chargeableKilos: 4.98,
  madeIn: 'US',
  madeInFrom: 'OWNER',
  auction: false,
  outsideUs: false,
  itemCountry: 'US',
  shippingForLaredo: true,
  shippingFor: 'US 78041',
  ratesChecked: '2026-12',
  correction: null,
  shippingOriginal: null,
  realKilos: 2.5,
  salesTaxBase: 225,
  feeBase: 15,
  extraKilos: 3,
  longestCm: 55.8,
  girthCm: 183.2,
  rates: {
    checked: '2026-12',
    warehouse: 'US 78041',
    salesTaxPercent: 8.25,
    salesTaxOnShipping: true,
    lowFeeUpTo: 50,
    lowFee: 10,
    fee: 15,
    kilosIncluded: 2,
    perKilo: 1,
    volumetricDivisor: 5000,
    northAmerica: ['US', 'CA'],
    taxFreeUpTo: 50,
    lowerImportTaxUpTo: 117,
    lowerImportTaxPercent: 17,
    higherImportTaxPercent: 19,
    otherImportTaxPercent: 33.5,
    ivaPercent: 16,
    mostValue: 1000,
    mostKilos: 70,
    longestCm: 270,
    mostGirthCm: 500,
    boxMarginCm: 5,
    boxHeightCm: 8,
  },
};

const SEARCH: SearchDefinition = {
  id: 's1',
  name: 'Dark crash',
  notes: null,
  priority: 'HIGH',
  criteria: {
    category: 'CYMBALS',
    keywords: null,
    brand: 'Zildjian',
    model: 'K Custom Dark Crash',
    size: '18 in',
    minCondition: 'VERY_GOOD',
    minPrice: null,
    maxPrice: 220,
    currency: 'USD',
    itemCountry: 'US',
    shipsToCountry: 'MX',
    shipsToPostalCode: null,
    leftOut: [],
    buyingFormats: [],
  },
  archived: false,
  createdAt: '2026-12-30T10:00:00Z',
  updatedAt: '2026-12-30T10:00:00Z',
  version: 0,
  newOffers: 3,
  subscriptions: [
    {
      id: 'sub1',
      definitionId: 's1',
      provider: 'ebay',
      providerName: 'eBay',
      providerReady: true,
      marketplace: 'EBAY_US',
      settings: {},
      schedule: { kind: 'EVERY_HOURS', hours: 6, at: null, zone: 'America/Mazatlan' },
      state: 'ACTIVE',
      nextRunAt: '2026-12-30T16:00:00Z',
      lastRunAt: null,
      lastSuccessAt: null,
      lastOutcome: null,
      consecutiveFailures: 0,
      openExecutionId: null,
      support: [
        { criterion: 'SIZE', support: 'APPROXIMATED', note: 'searched as words' },
        { criterion: 'PRICE', support: 'SUPPORTED', note: null },
      ],
      version: 4,
    },
  ],
};

const OVERVIEW: Overview = {
  activeSubscriptions: 1,
  pausedSubscriptions: 0,
  failingSubscriptions: 0,
  searches: 1,
  offers: { NEW: 3, SAVED: 1, CONTACTED: 0, PURCHASED: 0, DISMISSED: 2 },
  nextRunAt: '2026-12-30T16:00:00Z',
  providers: [EBAY],
  recentExecutions: [],
};

describe('Gear Scout', () => {
  let http: HttpTestingController;
  let fixture: ComponentFixture<ScoutPage>;
  let page: HTMLElement;

  beforeEach(async () => {
    localStorage.removeItem('scout.only-cymbals');
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([{ path: '', children: [] }]),
      ],
    });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(ScoutPage);
    page = fixture.nativeElement;
    fixture.detectChanges();
    (await vi.waitFor(() => http.expectOne('/api/marketwatch/overview'))).flush(OVERVIEW);
    http.expectOne('/api/marketwatch/search-definitions?archived=false').flush([SEARCH]);
    await fixture.whenStable();
  });

  const button = (label: string) =>
    [...page.querySelectorAll('button')].find((each) => each.textContent!.trim() === label)!;

  function open(tab: string): void {
    button(tab).click();
    fixture.detectChanges();
  }

  async function openFinds(found: { items: Offer[]; total: number; page: number; size: number }) {
    open('Finds');
    (
      await vi.waitFor(() => http.expectOne((r) => r.url === '/api/marketwatch/opportunities'))
    ).flush(found);
    http.expectOne('/api/marketwatch/verdicts').flush({ good: 4, notGood: 9, reasons: {} });
    await fixture.whenStable();
  }

  it('sums up finds, searches and sources', () => {
    expect(page.textContent).toContain('new finds');
    expect(page.querySelector('.number strong')!.textContent).toBe('3');
    expect(page.textContent).toContain('Not set up');
    expect(page.textContent).toContain('12 of 4000 calls today');
  });

  it('credits each find to its source and opens it only on the source', async () => {
    await openFinds({ items: [OFFER], total: 1, page: 0, size: 24 });
    expect(page.textContent).toContain('From eBay');
    expect(page.textContent).toContain('Zildjian K Custom Dark Crash 18');
    expect(page.textContent).toContain('$189.99 · $35.00 shipping');
    const link = page.querySelector<HTMLAnchorElement>('a.button[target=_blank]')!;
    expect(link.href).toBe('https://www.ebay.com/itm/1');
    expect(link.rel).toContain('noopener');
    expect(link.target).toBe('_blank');

    button('Save for later').click();
    const sent = http.expectOne('/api/marketwatch/opportunities/o1/decisions');
    expect(sent.request.body).toEqual({ version: 2, action: 'SAVE', reason: null });
  });

  it('judges a find with one press and keeps it in sight for the reasons', async () => {
    await openFinds({ items: [OFFER], total: 30, page: 0, size: 24 });

    expect(page.textContent).toContain('You judged 4 as good deals and 9 as not.');
    button('Good deal').click();
    const sent = http.expectOne('/api/marketwatch/opportunities/o1/verdict');
    expect(sent.request.body).toEqual({
      version: 2,
      good: true,
      reasons: [],
      item: null,
      most: null,
      currency: null,
    });
    const judged: Offer = {
      ...OFFER,
      state: 'SAVED',
      proposal: null,
      reviewVersion: 3,
      verdict: {
        good: true,
        reasons: [],
        item: null,
        most: null,
        judgedAt: '2026-12-30T11:00:00Z',
      },
    };
    sent.flush(judged);
    await vi.waitFor(() => expect(button('Rare')).toBeDefined());
    expect(page.textContent).toContain('Zildjian K Custom Dark Crash 18');
    expect(button('Too expensive')).toBeUndefined();
    const item = page.querySelector<HTMLInputElement>('#verdict-item-o1')!;
    expect(item.value).toBe('');

    item.value = '18 dark crash';
    page.querySelector<HTMLInputElement>('#verdict-most-o1')!.value = '200';
    button('Rare').click();
    const more = http.expectOne('/api/marketwatch/opportunities/o1/verdict');
    expect(more.request.body).toEqual({
      version: 3,
      good: true,
      reasons: ['RARE'],
      item: '18 dark crash',
      most: 200,
      currency: 'USD',
    });
    more.flush({ ...judged, reviewVersion: 4 });
    await vi.waitFor(() => expect(button('Show the next ones').disabled).toBe(false));

    button('Show the next ones').click();
    const next = await vi.waitFor(() =>
      http.expectOne((r) => r.url === '/api/marketwatch/opportunities'),
    );
    expect(next.request.params.get('page')).toBe('0');
  });

  it('shows only cymbals on every shelf until that is switched off', async () => {
    const asked = async () => {
      fixture.detectChanges();
      const request = await vi.waitFor(() =>
        http.expectOne((r) => r.url === '/api/marketwatch/opportunities'),
      );
      request.flush({ items: [OFFER], total: 1, page: 0, size: 24 });
      await fixture.whenStable();
      return [request.request.params.get('shelf'), request.request.params.get('cymbals')];
    };
    await openFinds({ items: [OFFER], total: 1, page: 0, size: 24 });
    button('Only cymbals').click();
    expect(await asked()).toEqual(['NEW', 'true']);
    button('Saved').click();
    expect(await asked()).toEqual(['SAVED', 'true']);
    button('Filtered out').click();
    expect(await asked()).toEqual(['SET_ASIDE', 'false']);
    expect(button('✓ Only cymbals')).toBeUndefined();
    button('New').click();
    expect(await asked()).toEqual(['NEW', 'true']);
    button('✓ Only cymbals').click();
    expect(await asked()).toEqual(['NEW', 'false']);
    expect(localStorage.getItem('scout.only-cymbals')).toBe('false');
  });

  it('sets aside what is no cymbal, and brings it back', async () => {
    await openFinds({ items: [], total: 0, page: 0, size: 24 });
    button('Filtered out').click();
    fixture.detectChanges();
    const asked = await vi.waitFor(() =>
      http.expectOne((r) => r.url === '/api/marketwatch/opportunities'),
    );
    expect(asked.request.params.get('shelf')).toBe('SET_ASIDE');
    const stand: Offer = {
      ...OFFER,
      title: 'Cymbal Arm Stand',
      quote: QUOTE,
      setAside: { reason: 'TITLE_WORD', word: 'arm' },
    };
    asked.flush({ items: [stand], total: 1, page: 0, size: 24 });
    await fixture.whenStable();
    expect(page.textContent).toContain('The title says “arm”');
    expect(page.textContent).not.toContain('Delivered in Mexico');

    button('This is a cymbal').click();
    http.expectOne('/api/marketwatch/opportunities/o1/cymbal').flush({ ...stand, setAside: null });
    await vi.waitFor(() => expect(button('This is a cymbal')).toBeUndefined());
    expect(page.textContent).toContain('It is among the new finds again.');
    expect(button('Show the next ones').disabled).toBe(false);
  });

  it('shows what a cymbal costs delivered in Mexico, with its parts', async () => {
    await openFinds({ items: [{ ...OFFER, quote: QUOTE }], total: 1, page: 0, size: 24 });

    expect(page.textContent).toContain('Delivered in Mexico');
    expect(page.textContent).toContain('$302.44');
    expect(page.textContent).toContain('≈ MX$5,444');
    expect(page.textContent).toContain('partly estimated');
    expect(page.textContent).not.toContain('without shipping');
    expect(page.textContent).toContain('Texas sales tax, 8.25%');
    expect(page.textContent).toContain('Mexican import tax, 19%');
    expect(page.textContent).toContain('IVA on the fee');
    expect(page.textContent).toContain('read from the title');

    button('Correct the estimates').click();
    fixture.detectChanges();
    const made = page.querySelector<HTMLInputElement>('#quote-made-o1')!;
    made.value = 'ca';
    button('Save').click();
    const sent = http.expectOne('/api/marketwatch/opportunities/o1/quote');
    expect(sent.request.method).toBe('PUT');
    expect(sent.request.body).toEqual({
      diameterInches: null,
      grams: null,
      boxLength: null,
      boxWidth: null,
      boxHeight: null,
      madeIn: 'CA',
    });
  });

  it('asks for the diameter and never counts unknown shipping as free', async () => {
    const without: Quote = {
      ...QUOTE,
      status: 'NEEDS_DIAMETER',
      total: null,
      totalInPesos: null,
      shipping: null,
      shippingForLaredo: false,
      shippingFor: 'MX',
      diameterInches: null,
      diameterFrom: 'UNKNOWN',
    };
    await openFinds({ items: [{ ...OFFER, quote: without }], total: 1, page: 0, size: 24 });

    expect(page.textContent).toContain(
      'Give the diameter to see what it costs delivered in Mexico.',
    );
    expect(page.textContent).toContain('eBay gave the shipping for MX, not for Laredo.');
    expect(page.textContent).not.toContain('Delivered in Mexico');
    expect(button('Give the diameter')).toBeTruthy();
  });

  it('hides what is older than its source allows', async () => {
    await openFinds({
      items: [{ ...OFFER, hidden: true, title: null, price: null, imageUrl: null }],
      total: 1,
      page: 0,
      size: 24,
    });
    expect(page.textContent).toContain('Older than eBay allows to show');
    expect(page.querySelector('.picture img')).toBeNull();
  });

  it('shows what a source can only approximate, and runs a search by hand', async () => {
    open('Searches');
    (await vi.waitFor(() => http.expectOne('/api/marketwatch/providers'))).flush([EBAY]);
    http
      .match('/api/marketwatch/search-definitions?archived=false')
      .forEach((request) => request.flush([SEARCH]));
    await fixture.whenStable();
    expect(page.textContent).toContain('Dark crash');
    expect(page.textContent).toContain('Every 6 hours');
    expect(page.querySelector('.support')!.textContent).toContain('Size: Approximated');
    expect(page.querySelector('.support')!.textContent).not.toContain('Price');

    button('Run now').click();
    http.expectOne('/api/marketwatch/subscriptions/sub1/run').flush({ id: 'e1' });
  });

  it('names the missing keys of a source without showing any value', async () => {
    open('Sources');
    (await vi.waitFor(() => http.expectOne('/api/marketwatch/providers'))).flush([EBAY]);
    await fixture.whenStable();
    expect(page.textContent).toContain('CYMBAL_EBAY_CLIENT_ID');
    expect(page.textContent).toContain('Sandbox, with test listings only');
    expect(page.textContent).toContain('Not kept');
  });
});

describe('SearchForm', () => {
  it('sends a search in common words with where and how often it runs', async () => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(SearchForm);
    fixture.componentRef.setInput('providers', [{ ...EBAY, status: 'READY' }]);
    fixture.detectChanges();
    const form: HTMLElement = fixture.nativeElement;
    const type = (id: string, value: string) => {
      const field = form.querySelector<HTMLInputElement>(`#${id}`)!;
      field.value = value;
      field.dispatchEvent(new Event('input'));
    };
    type('search-name', 'Shure SM7B');
    const category = form.querySelector<HTMLSelectElement>('#search-category')!;
    category.value = 'MICROPHONES';
    category.dispatchEvent(new Event('change'));
    type('search-brand', 'Shure');
    type('search-model', 'SM7B');
    type('search-max', '300');
    [...form.querySelectorAll('button')]
      .find((b) => b.textContent!.trim() === 'Add a source')!
      .click();
    fixture.detectChanges();
    form.querySelector('form')!.dispatchEvent(new Event('submit'));

    const sent = http.expectOne('/api/marketwatch/search-definitions');
    expect(sent.request.body.search.criteria).toMatchObject({
      category: 'MICROPHONES',
      brand: 'Shure',
      model: 'SM7B',
      maxPrice: 300,
      currency: 'USD',
      shipsToCountry: 'MX',
    });
    expect(sent.request.body.subscriptions).toEqual([
      {
        provider: 'ebay',
        marketplace: 'EBAY_US',
        settings: {},
        schedule: expect.objectContaining({ kind: 'EVERY_HOURS', hours: 6 }),
      },
    ]);
  });

  it('keeps the words to leave out while they are typed, and sends them one by one', () => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(SearchForm);
    fixture.componentRef.setInput('search', {
      ...SEARCH,
      criteria: { ...SEARCH.criteria, leftOut: ['B8', 'China set'] },
    });
    fixture.detectChanges();
    const form: HTMLElement = fixture.nativeElement;
    const field = form.querySelector<HTMLInputElement>('#search-unwanted')!;
    expect(field.value).toBe('B8, China set');
    field.value = 'B8, China set, ';
    field.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    expect(field.value).toBe('B8, China set, ');
    field.value = 'B8, China set, zbt';
    field.dispatchEvent(new Event('input'));
    form.querySelector('form')!.dispatchEvent(new Event('submit'));
    const sent = http.expectOne((r) => r.method === 'PUT').request.body;
    expect(sent.search.criteria.leftOut).toEqual(['B8', 'China set', 'zbt']);
  });

  it('asks eBay for shipping to Laredo for a new search for cymbals', () => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    const fixture = TestBed.createComponent(SearchForm);
    fixture.componentRef.setInput('providers', [{ ...EBAY, status: 'READY' }]);
    fixture.detectChanges();
    const form: HTMLElement = fixture.nativeElement;
    expect(form.querySelector<HTMLInputElement>('#search-ships')!.value).toBe('US');
    expect(form.querySelector<HTMLInputElement>('#search-postal')!.value).toBe('78041');
    expect(form.textContent).toContain("Estafeta's address in Laredo is US 78041.");
  });

  it('fills itself in from a link of eBay and saves only when asked', () => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(SearchForm);
    fixture.componentRef.setInput('providers', [{ ...EBAY, status: 'READY' }]);
    fixture.detectChanges();
    const form: HTMLElement = fixture.nativeElement;
    const read = (address: string) => {
      form.querySelector<HTMLInputElement>('#search-link')!.value = address;
      form.querySelector<HTMLButtonElement>('.link button')!.click();
      fixture.detectChanges();
    };
    read('https://www.ebay.com/itm/1');
    expect(form.querySelector('[role=alert]')!.textContent).toContain('not a search on eBay');

    read(
      'https://www.ebay.com/sch/i.html?_nkw=cymbal&_udhi=850&LH_PrefLoc=3&rt=nc&LH_BIN=1&LH_Sold=1',
    );
    expect(form.querySelector('[role=alert]')).toBeNull();
    expect(form.querySelector('[role=status]')!.textContent).toContain('LH_Sold=1');
    http.expectNone(() => true);

    form.querySelector('form')!.dispatchEvent(new Event('submit'));
    const { search, subscriptions: sources } = http.expectOne('/api/marketwatch/search-definitions')
      .request.body;
    expect(search.name).toBe('cymbal ≤ 850 USD');
    expect(search.criteria).toMatchObject({
      category: 'CYMBALS',
      keywords: 'cymbal',
      maxPrice: 850,
      currency: 'USD',
      shipsToCountry: 'US',
      shipsToPostalCode: '78041',
      buyingFormats: ['FIXED_PRICE'],
    });
    expect(sources).toHaveLength(1);
    expect(sources[0]).toMatchObject({
      provider: 'ebay',
      marketplace: 'EBAY_US',
      settings: { region: 'NORTH_AMERICA' },
    });
  });
});

describe('FindPage', () => {
  it('shows every step of the cost delivered in Mexico, with its formula', async () => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    });
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(FindPage);
    fixture.componentRef.setInput('id', 'o1');
    fixture.detectChanges();
    (await vi.waitFor(() => http.expectOne('/api/marketwatch/opportunities/o1'))).flush({
      offer: { ...OFFER, quote: QUOTE },
      snapshots: [],
      sightings: [],
      decisions: [],
    });
    await fixture.whenStable();
    fixture.detectChanges();
    const page: HTMLElement = fixture.nativeElement;

    const stops = [...page.querySelectorAll('.route h3')].map((each) => each.textContent.trim());
    expect(stops).toEqual(['Seller, US', 'Estafeta, Laredo', 'Mexican customs', 'Your home']);
    const paid = [...page.querySelectorAll('.adds strong')].map((each) => each.textContent.trim());
    expect(paid).toEqual(['$243.56', '$58.88', '$302.44']);
    expect(page.textContent).toContain('$225.00 × 8.25%, on the price and the shipping');
    expect(page.textContent).toContain('55.8 × 55.8 × 8 cm / 5,000');
    expect(page.textContent).toContain(
      '$15.00 for goods above $50.00, and 3 × $1.00 for the kilos above 2',
    );
    expect(page.textContent).toContain(
      '$200.00 × 19%, because it was made in US and costs more than $117.00',
    );
    expect(page.textContent).toContain('$18.00 × 16%');
    expect(page.textContent).toContain('$302.44');
    expect(page.textContent).toContain('Sales tax is charged on the shipping too.');
    expect(page.textContent).toContain(
      'From US or CA: 0% up to $50.00, 17% up to $117.00, 19% above.',
    );
    expect(page.textContent).toContain('IVA');
  });

  it('flags what to check before buying and the limits that are broken', () => {
    const risky: Quote = {
      ...QUOTE,
      status: 'ASK_ESTAFETA',
      price: { amount: 1200, currency: 'USD' },
      total: null,
      madeIn: null,
      shipping: null,
      auction: true,
    };
    expect(limits(risky)[0]).toMatchObject({ ok: false, value: '$1,200.00' });
    expect(
      checks(risky)
        .filter((each) => !each.ok)
        .map((each) => each.text),
    ).toEqual([
      'The shipping to Laredo is not known. Check it again, or ask the seller.',
      'Where it was made is not known. If not in the United States or Canada, the import tax could be 33.5%: $174.00 more.',
      'Compare the diameter with the listing. It was not given by you.',
      'It is an auction, so the total will go up with each bid.',
    ]);
    expect(steps(risky)).toHaveLength(2);
  });

  it('explains why a cheap cymbal pays no import tax', () => {
    const cheap: Quote = {
      ...QUOTE,
      price: { amount: 49.95, currency: 'USD' },
      importTax: { amount: 0, currency: 'USD' },
      importTaxPercent: 0,
      madeInFrom: 'TITLE',
    };
    const all = (q: Quote) => JSON.stringify([steps(q), checks(q)]);
    expect(all(cheap)).toContain('The title says that it was made in US.');
    const unknown: Quote = { ...cheap, madeIn: null, madeInFrom: 'UNKNOWN' };
    expect(all(unknown)).toContain('it costs up to $50.00');
    expect(all(unknown)).toContain('the import tax could be 33.5%: $16.73 more');
    const dearer = { ...unknown, price: { amount: 75, currency: 'USD' }, importTaxPercent: 17 };
    expect(all(dearer)).toContain(
      '$75.00 × 17%, because it is sent from US and costs up to $117.00',
    );
    expect(all(unknown)).not.toContain('so the higher import tax counts');
  });
});

describe('QuotePage', () => {
  it('works out the example of the issue at once, with every step', async () => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    });
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(QuotePage);
    fixture.detectChanges();
    const sent = await vi.waitFor(() => http.expectOne('/api/marketwatch/quotes'));
    expect(sent.request.body).toEqual(EXAMPLE);
    sent.flush(QUOTE);
    await fixture.whenStable();
    fixture.detectChanges();
    const page: HTMLElement = fixture.nativeElement;
    expect(page.textContent).toContain('Total delivered in Mexico');
    expect(page.textContent).toContain('$302.44');

    const price = page.querySelector<HTMLInputElement>('#quote-price')!;
    price.value = '120';
    page.querySelector('form')!.dispatchEvent(new Event('submit'));
    expect(http.expectOne('/api/marketwatch/quotes').request.body).toMatchObject({
      price: 120,
      type: 'RIDE',
      madeIn: 'US',
    });
  });
});
