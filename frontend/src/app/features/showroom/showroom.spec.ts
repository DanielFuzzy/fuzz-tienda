import { provideHttpClient } from '@angular/common/http';
import {
  HttpTestingController,
  TestRequest,
  provideHttpClientTesting,
} from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import {
  Router,
  convertToParamMap,
  provideRouter,
  withComponentInputBinding,
} from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { arrange } from './arrangement';
import { CatalogPage } from './catalog-page';
import { ExhibitPage } from './exhibit-page';
import { Gift } from './gifts.api';
import { LandingPage } from './landing-page';
import { ShowroomFrame } from './showroom-frame';
import { language, useLanguage } from '../../shared/i18n/i18n';
import { PageSubject } from '../../shared/i18n/page-titles';
import { ShopCurrency, pricedIn } from './shop-currency';
import { Exhibit, ShopContact, priceOf } from './showroom.api';
import {
  NOTHING,
  ORDERS,
  Order,
  Wishes,
  choicesOf,
  matching,
  paramsOf,
  priceRanges,
  sorted,
  wishesFrom,
} from './wishes';

const exhibit = (id: string, more: Partial<Exhibit> = {}): Exhibit => ({
  id,
  manufacturer: 'Zildjian',
  productLine: 'K',
  model: `Crash ${id}`,
  type: 'CRASH',
  diameterInches: 18,
  grade: 'GOOD',
  availability: 'IN_COLLECTION_NOT_FOR_SALE',
  price: null,
  recency: 1,
  cutOut: false,
  photo: null,
  ...more,
});
const GIFTS = '/api/showroom/gifts';
/** In the first case, in a column where no cymbal stands. */
const gift = (more: Partial<Gift> = {}): Gift => ({
  id: 'g1',
  name: 'Plumilla',
  description: null,
  figure: 'PICK',
  placement: { displayCase: 1, column: 1, x: 0.5, size: 1, angle: 0 },
  claim: null,
  ...more,
});
const pesos = (amount: number) => ({ amount, currency: 'MXN' });

const COLLECTION = [
  exhibit('a', { cutOut: true, recency: 3 }),
  exhibit('b', { diameterInches: 14, photo: 'p1', price: pesos(1500), recency: 4 }),
  exhibit('c', {
    manufacturer: 'Sabian',
    productLine: 'HHX',
    diameterInches: 20,
    availability: 'AVAILABLE_FOR_PURCHASE',
    price: { amount: 250, currency: 'USD' },
    recency: 1,
  }),
  exhibit('d', {
    manufacturer: 'Paiste',
    productLine: '2002',
    model: 'Sound Edge',
    type: 'HI_HAT',
    diameterInches: 14,
    grade: null,
    availability: 'SOLD',
    recency: 2,
  }),
];

let http: HttpTestingController;

const scrolled = vi.fn();

beforeEach(() => {
  sessionStorage.clear();
  localStorage.removeItem('cymbal-vault.language');
  void useLanguage('en');
  // The test browser has neither.
  scrolled.mockClear();
  Element.prototype.scrollIntoView = scrolled;
  vi.stubGlobal('matchMedia', () => ({
    matches: false,
    addEventListener: vi.fn(),
    removeEventListener: vi.fn(),
  }));
  TestBed.configureTestingModule({
    providers: [
      provideRouter(
        [
          { path: 'catalogo', component: LandingPage },
          { path: 'catalogo/platillos', component: CatalogPage },
          { path: 'catalogo/:id', component: ExhibitPage },
        ],
        withComponentInputBinding(),
      ),
      provideHttpClient(),
      provideHttpClientTesting(),
    ],
  });
  http = TestBed.inject(HttpTestingController);
});

describe('searching the public collection', () => {
  const ids = (change: Partial<Wishes>) =>
    matching(COLLECTION, { ...NOTHING, ...change }).map((each) => each.id);

  it('understands what people type', () => {
    expect(ids({})).toEqual(['a', 'b', 'c', 'd']);
    expect(ids({ text: 'zildjian 18"' })).toEqual(['a']);
    expect(ids({ text: "platillos Zildjian de 14''" })).toEqual(['b']);
    expect(ids({ text: 'SABIÁN crashes' })).toEqual(['c']);
    for (const written of ['hihat 14', 'Hi hat 14', 'hi-hats']) {
      expect(ids({ text: written }), written).toEqual(['d']);
    }
    // 20 inches, not the beginning of 2002.
    expect(ids({ text: '20' })).toEqual(['c']);
    expect(ids({ text: 'paiste 2002' })).toEqual(['d']);
  });

  it('takes several brands, sizes and types at once', () => {
    expect(ids({ brands: ['Zildjian', 'Sabian'] })).toEqual(['a', 'b', 'c']);
    expect(ids({ sizes: [14, 20] })).toEqual(['b', 'c', 'd']);
    expect(ids({ brands: ['Zildjian', 'Paiste'], sizes: [14], types: ['HI_HAT'] })).toEqual(['d']);
    expect(ids({ grades: ['GOOD'], availabilities: ['SOLD'] })).toEqual([]);
  });

  it('never compares amounts of different currencies', () => {
    expect(ids({ price: { currency: 'MXN', min: 200, max: null } })).toEqual(['b']);
    expect(ids({ price: { currency: 'USD', min: 200, max: 300 } })).toEqual(['c']);
    expect(ids({ price: { currency: 'USD', min: null, max: 100 } })).toEqual([]);
    expect(sorted(COLLECTION, 'CHEAPEST').map((each) => each.id)).toEqual(['b', 'c', 'd', 'a']);
  });

  it('counts each value together with the other wishes', () => {
    const brands = (wishes: Partial<Wishes>) =>
      choicesOf(
        COLLECTION,
        { ...NOTHING, ...wishes },
        'brands',
        (one) => one.manufacturer,
        (a, b) => a.localeCompare(b),
      ).map(({ value, count, chosen }) => `${value} ${count}${chosen ? ' chosen' : ''}`);
    expect(brands({ sizes: [14] })).toEqual(['Paiste 1', 'Zildjian 1']);
    expect(brands({ sizes: [14], brands: ['Sabian'] })).toEqual([
      'Paiste 1',
      'Sabian 0 chosen',
      'Zildjian 1',
    ]);
  });

  it('offers ranges only when there are enough prices', () => {
    expect(priceRanges(COLLECTION, 'MXN')).toEqual([]);
    const priced = [900, 1200, 2100, 2600, 4300, 9000].map((amount, i) =>
      exhibit(`${i}`, { price: pesos(amount) }),
    );
    expect(priceRanges(priced, 'MXN')).toEqual([
      { min: null, max: 2000 },
      { min: 2000, max: 4500 },
      { min: 4500, max: null },
    ]);
  });

  it('survives the way through the address, which may be nonsense', () => {
    const wishes: Wishes = {
      text: 'dark',
      brands: ['Istanbul Agop', 'Meinl'],
      sizes: [14, 14.5],
      types: ['RIDE'],
      grades: ['MINT'],
      availabilities: ['RESERVED'],
      price: { currency: 'MXN', min: null, max: 3000 },
    };
    expect(wishesFrom(convertToParamMap(paramsOf(wishes)))).toEqual(wishes);
    expect(
      wishesFrom(
        convertToParamMap({ size: 'big', type: 'toString', min: '-1', max: 'x', currency: 'MXN' }),
      ),
    ).toEqual(NOTHING);
  });
});

describe('the display case', () => {
  const many = (sizes: number, each: number) =>
    Array.from({ length: sizes * each }, (_, i) =>
      exhibit(`${i}`.padStart(3, '0'), {
        diameterInches: 8 + (i % sizes),
        manufacturer: i % 2 ? 'Meinl' : 'Sabian',
      }),
    );
  const sections = (all: Exhibit[], order: Order, seed = 1) =>
    arrange(all, order, seed).flatMap((each) => (each ? [each] : []));
  const ids = (all: Exhibit[], order: Order, seed = 1) =>
    sections(all, order, seed).flatMap((section) => section.exhibits.map((one) => one.id));

  it.each([
    [0, 0],
    [1, 1],
    [5, 4],
    [3, 60],
    [16, 2],
    [20, 3],
  ])('holds %i sizes with %i cymbals each, every cymbal once', (sizes, each) => {
    const all = many(sizes, each);
    for (const order of Object.keys(ORDERS) as Order[]) {
      expect(arrange(all, order, 1)).toHaveLength(8);
      expect(new Set(ids(all, order))).toEqual(new Set(all.map((one) => one.id)));
      expect(ids(all, order)).toHaveLength(all.length);
      // Whatever order the server answers in.
      expect(ids([...all].reverse(), order)).toEqual(ids(all, order));
    }
    const inches = sections(all, 'SMALLEST').flatMap((section) =>
      section.exhibits.map((one) => one.diameterInches),
    );
    expect(inches).toEqual([...inches].sort((a, b) => a - b));
  });

  it('is mixed differently for every visit, and evenly filled', () => {
    const all = many(6, 10);
    expect(ids(all, 'MIXED', 1)).not.toEqual(ids(all, 'MIXED', 2));
    expect(sections(all, 'MIXED').map((each) => each.exhibits.length)).toEqual(
      expect.arrayContaining([7, 8]),
    );
    expect(sections(all, 'MIXED')).toHaveLength(8);
    const sizes = sections(all, 'MIXED').map(
      (each) => new Set(each.exhibits.map((one) => one.diameterInches)).size,
    );
    expect(Math.min(...sizes)).toBeGreaterThan(1);
  });

  it('names what the cymbals of a column have in common', () => {
    const labels = (order: Order) => sections(COLLECTION, order).map((each) => each.label);
    expect(labels('SMALLEST')).toEqual(['14″', '18″', '20″']);
    expect(labels('LARGEST')).toEqual(['20″', '18″', '14″']);
    expect(labels('NAME')).toEqual(['Paiste', 'Sabian', 'Zildjian']);
    expect(labels('CHEAPEST')).toEqual([
      '1,500 MXN',
      '250 USD',
      'Ask for the price',
      'Ask for the price',
    ]);
    expect(labels('MIXED')).toEqual(['', '', '', '']);
    expect(sections(many(20, 1), 'SMALLEST').some((each) => each.label.includes(' – '))).toBe(true);
  });
});

describe('the currency of the shop', () => {
  const inDollars = exhibit('usd', {
    price: {
      amount: 250,
      currency: 'USD',
      converted: [{ amount: 4586.4, currency: 'MXN', rateDate: '2026-12-24' }],
    },
  });
  const inPesos = exhibit('mxn', { price: { amount: 5000, currency: 'MXN', converted: [] } });

  it('shows a converted price as such, and keeps what the owner has set', () => {
    const shown = pricedIn(inDollars, 'MXN');
    expect(priceOf(shown)).toBe('≈ MX$4,586');
    expect(shown.price).toMatchObject({ set: { amount: 250, currency: 'USD' } });
    expect(priceOf(pricedIn(inDollars, 'USD'))).toBe('$250.00');
    // Without a rate, nothing is made up.
    expect(pricedIn(inPesos, 'USD')).toBe(inPesos);
    expect(priceOf(pricedIn(exhibit('none'), 'MXN'))).toBe('Ask for the price');
  });

  it('compares prices that were set in different currencies', () => {
    const all = [inPesos, inDollars].map((each) => pricedIn(each, 'MXN'));
    expect(sorted(all, 'CHEAPEST').map((each) => each.id)).toEqual(['usd', 'mxn']);
    const below = (currency: string, max: number) =>
      matching(all, { ...NOTHING, price: { currency, min: null, max } }).map((each) => each.id);
    expect(below('MXN', 4800)).toEqual(['usd']);
    // A link from somebody who looks at dollars.
    expect(below('USD', 300)).toEqual(['usd']);
    expect(below('EUR', 9999)).toEqual([]);
  });

  it('comes with the language, in one choice that is remembered', async () => {
    await useLanguage('es');
    const fixture = TestBed.createComponent(ShowroomFrame);
    fixture.detectChanges();
    TestBed.inject(HttpTestingController)
      .expectOne('/api/showroom/privacy')
      .flush({ name: 'Shop', address: 'Street 1', email: 'privacy@shop.example' });
    await fixture.whenStable();
    const frame: HTMLElement = fixture.nativeElement;
    expect(frame.querySelector('footer a')!.getAttribute('href')).toBe('/privacidad');
    const buttons = [...frame.querySelectorAll<HTMLButtonElement>('cv-currency-switch button')];
    const pressed = () =>
      buttons
        .filter((each) => each.getAttribute('aria-pressed') === 'true')
        .map((each) => each.getAttribute('aria-label'));
    expect(frame.querySelector('cv-language-switch')).toBeNull();
    expect(pressed()).toEqual(['MXN · Español']);
    buttons[1].click();
    await fixture.whenStable();
    expect(pressed()).toEqual(['USD · English']);
    expect(TestBed.inject(ShopCurrency).code()).toBe('USD');
    expect(language()).toBe('en');
    expect(localStorage.getItem('cymbal-vault.language')).toBe('en');
    buttons[0].click();
    await vi.waitFor(() => expect(language()).toBe('es'));
    expect(TestBed.inject(ShopCurrency).code()).toBe('MXN');
    await useLanguage('en');
  });
});

describe('LandingPage', () => {
  let harness: RouterTestingHarness;
  let page: HTMLElement;
  const url = () => TestBed.inject(Router).url;
  const button = (name: string) =>
    [...page.querySelectorAll('button')].find((each) => each.textContent.trim().startsWith(name))!;

  async function open(): Promise<void> {
    harness = await RouterTestingHarness.create('/catalogo');
    page = harness.routeNativeElement!;
    http.expectOne('/api/showroom/cymbals').flush(COLLECTION);
    await harness.fixture.whenStable();
  }

  it('can try again after a failure', async () => {
    harness = await RouterTestingHarness.create('/catalogo');
    page = harness.routeNativeElement!;
    http
      .expectOne('/api/showroom/cymbals')
      .flush(null, { status: 503, statusText: 'Service Unavailable' });
    await harness.fixture.whenStable();
    expect(page.querySelector('[role=alert]')!.textContent).toContain("can't be reached");
    button('Try again').click();
    await vi.waitFor(() => {
      harness.fixture.detectChanges();
      http.expectOne('/api/showroom/cymbals').flush(COLLECTION);
    });
    await harness.fixture.whenStable();
    expect(page.querySelector('[role=alert]')).toBeNull();
    expect(page.textContent).toContain('cymbals in our collection');
  });

  it('has two ways in, and the number of cymbals from the server', async () => {
    await open();
    expect(page.querySelector('.collection')!.textContent).toMatch(/4\s+cymbals in our collection/);
    // Searching and one closed case, nothing else.
    expect(
      [...page.querySelectorAll('a, button, [role=button]')].map((each) => each.textContent.trim()),
    ).toEqual(['Search', expect.stringMatching(/^Display case:\s*Open the case$/)]);

    page.querySelector('input')!.value = ' zildjian 18 ';
    page.querySelector('form')!.dispatchEvent(new Event('submit', { cancelable: true }));
    await vi.waitFor(() => expect(url()).toBe('/catalogo/platillos?q=zildjian%2018&view=grid'));
    http.expectOne('/api/showroom/cymbals').flush([]);
  });

  it('opens the case, sorts it, and leads into the chosen column', async () => {
    await open();
    expect(page.querySelectorAll('.hit, .sections, cv-order-buttons')).toHaveLength(0);
    button('Display case').click();
    await harness.fixture.whenStable();
    // The lid stays for its movement, and the keyboard goes inside.
    expect(page.querySelector('.scene')!.className).toBe('scene lidded');
    expect(document.activeElement).toBe(page.querySelector('.hit'));

    button('Size').click();
    await harness.fixture.whenStable();
    const labels = () =>
      [...page.querySelectorAll('.sections strong')].map((each) => each.textContent);
    expect(labels()).toEqual(['14″', '18″', '20″']);
    button('Size').click();
    await harness.fixture.whenStable();
    expect(labels()).toEqual(['20″', '18″', '14″']);

    page.querySelector<HTMLButtonElement>('.sections button')!.click();
    await vi.waitFor(() => expect(url()).toBe('/catalogo/platillos?sort=LARGEST&look=3'));
    http.expectOne('/api/showroom/cymbals').flush(COLLECTION);
    http.expectOne(GIFTS).flush([]);
    await harness.fixture.whenStable();
    page = harness.routeNativeElement!;
    expect(page.querySelector('.where')!.textContent).toContain('20″');
    // It is still open here, without a lid.
    expect(page.querySelector('.lid')).toBeNull();
  });

  it('remembers the search of this tab, until it is cleared', async () => {
    sessionStorage.setItem(
      'fuzz-showroom',
      JSON.stringify({ catalog: { brand: ['Zildjian'], look: 2 }, opened: true, seed: 5 }),
    );
    await open();
    expect(page.querySelector('.opener')).toBeNull();
    expect(page.querySelector('.kept')!.textContent).toContain('2 cymbals');
    expect(page.querySelector('.next a')!.getAttribute('href')).toBe(
      '/catalogo/platillos?brand=Zildjian',
    );
    button('Clear filters').click();
    await harness.fixture.whenStable();
    expect(page.querySelector('.kept, .shadow')).toBeNull();
    expect(JSON.parse(sessionStorage.getItem('fuzz-showroom')!)).toMatchObject({ catalog: {} });
  });

  it('copes with a memory that makes no sense', async () => {
    sessionStorage.setItem('fuzz-showroom', '{"catalog":7,"opened":"yes"');
    await open();
    expect(page.querySelector('.opener')).not.toBeNull();
  });
});

describe('CatalogPage', () => {
  let harness: RouterTestingHarness;
  let page: HTMLElement;
  const url = () => TestBed.inject(Router).url;

  async function open(answer: Exhibit[], query = '', gifts: Gift[] = []): Promise<void> {
    harness = await RouterTestingHarness.create(`/catalogo/platillos${query}`);
    page = harness.routeNativeElement!;
    http.expectOne('/api/showroom/cymbals').flush(answer);
    // Gifts only lie in the cases.
    http.match(GIFTS).forEach((each) => each.flush(gifts));
    await harness.fixture.whenStable();
  }

  const press = async (label: string) => {
    const buttons = [...page.querySelectorAll('button')];
    const says = (each: HTMLElement) => (each.ariaLabel ?? each.textContent).trim();
    (buttons.find((each) => says(each) === label) ??
      buttons.find((each) => says(each).startsWith(label)))!.click();
    await harness.fixture.whenStable();
  };
  const cards = () =>
    [...page.querySelectorAll('.cards a')].map((each) =>
      each.getAttribute('href')!.replace('/catalogo/', ''),
    );
  const inRow = () =>
    [...page.querySelectorAll('cv-cymbal-row .cymbal')].map((each) =>
      each.getAttribute('data-cymbal'),
    );

  it('filters by several brands and sizes, and keeps that in the address', async () => {
    await open(COLLECTION, '?view=grid&sort=NEWEST');
    expect(cards()).toEqual(['c', 'd', 'a', 'b']);
    await press('Zildjian');
    await press('Sabian');
    expect(cards()).toEqual(['c', 'a', 'b']);
    await press('14″');
    expect(cards()).toEqual(['b']);
    expect(url()).toBe(
      '/catalogo/platillos?brand=Zildjian&brand=Sabian&size=14&sort=NEWEST&view=grid',
    );
    expect(page.querySelector('.result')!.textContent).toContain('Zildjian · Sabian · 14″');
    await press('Clear filters');
    expect(cards()).toHaveLength(4);
    expect(url()).toBe('/catalogo/platillos?sort=NEWEST&view=grid');
  });

  it('shows what can be bought first, or nothing else', async () => {
    const forSale = exhibit('e', { availability: 'AVAILABLE_FOR_PURCHASE', price: pesos(900) });
    await open([...COLLECTION, forSale], '?view=grid');
    expect(cards()).toHaveLength(5);
    const states = [...page.querySelectorAll('.state cv-availability-badge')];
    const sellable = states.map((each) => each.textContent === 'Available to buy');
    expect(sellable).toEqual([...sellable].sort((a, b) => +b - +a));
    expect(sellable[0]).toBe(true);
    await press('Available only');
    expect(cards()).toHaveLength(sellable.filter(Boolean).length);
    expect(url()).toBe('/catalogo/platillos?status=AVAILABLE_FOR_PURCHASE&view=grid');
    expect(page.querySelector('details')!.open).toBe(false);
    await press('Available only');
    expect(cards()).toHaveLength(5);
  });

  it('keeps filters and sorting in a sheet on a phone', async () => {
    vi.stubGlobal('matchMedia', () => ({
      matches: true,
      addEventListener: vi.fn(),
      removeEventListener: vi.fn(),
    }));
    // The test browser can't open one.
    HTMLDialogElement.prototype.showModal ??= function (this: HTMLDialogElement) {
      this.open = true;
    };
    HTMLDialogElement.prototype.close ??= function (this: HTMLDialogElement) {
      this.open = false;
      this.dispatchEvent(new Event('close'));
    };
    await open(COLLECTION, '?view=grid&q=zildjian&size=14&sort=NEWEST');
    const sheet = page.querySelector('dialog')!;
    expect(sheet.open).toBe(false);
    await press('Filters and sorting (2)');
    expect(sheet.open).toBe(true);
    const show = () => sheet.querySelector('.primary')!.textContent.trim();
    expect(show()).toBe('Show 1 cymbal');
    sheet.querySelector<HTMLElement>('.head button')!.click();
    await harness.fixture.whenStable();
    // The words are in sight above, so they stay.
    expect(url()).toBe('/catalogo/platillos?q=zildjian&sort=NEWEST&view=grid');
    expect(show()).toBe('Show 2 cymbals');
    sheet.querySelector<HTMLElement>('.primary')!.click();
    expect(sheet.open).toBe(false);
  });

  it('says what a price is, or to ask for it, and nothing for what is sold', async () => {
    await open(COLLECTION, '?view=grid&sort=NAME');
    const states = [...page.querySelectorAll('.state strong')].map((each) => each.textContent);
    expect(states).toEqual(['', '$250.00', 'Ask for the price', 'MX$1,500.00']);
    expect(page.querySelector('.sold')!.textContent).toBe('Sold');
  });

  it('opens a section of a case, and leads out again without losing the search', async () => {
    await open(COLLECTION, '?brand=Zildjian&sort=SMALLEST');
    const hits = () => [...page.querySelectorAll<SVGElement>('.hit')];
    // Who searches doesn't have to open anything.
    expect(page.querySelector('.opener')).toBeNull();
    // The sold Paiste is only a shadow, and the column with the Sabian can't be opened.
    expect(hits().map((each) => each.getAttribute('aria-label'))).toEqual([
      '14″, 1 cymbal: Zildjian',
      '18″, 1 cymbal: Zildjian',
    ]);
    expect(page.querySelector('.shadow')!.getAttribute('data-cymbal')).toBe('d');
    hits()[1].dispatchEvent(new MouseEvent('click', { bubbles: true }));
    await harness.fixture.whenStable();
    expect(scrolled).toHaveBeenCalledOnce();
    expect(inRow()).toEqual(['a']);
    expect(url()).toBe('/catalogo/platillos?brand=Zildjian&sort=SMALLEST&look=4');
    expect(page.querySelector('.quick')!.textContent).toContain('Ask for the price');
    expect(page.querySelector('cv-cymbal-row img')!.getAttribute('src')).toBe(
      '/api/showroom/cymbals/a/front',
    );
    await press('Back to the case');
    expect(inRow()).toEqual([]);
    expect(url()).toBe('/catalogo/platillos?brand=Zildjian&sort=SMALLEST');
  });

  it('follows a shared link to the cymbal, wherever it stands now', async () => {
    // An older link, which still names one of two cases.
    await open(COLLECTION, '?look=2-1&cymbal=d');
    expect(inRow()).toEqual(['d']);
    expect(page.querySelector('.quick h3')!.textContent).toBe('Paiste 2002 Sound Edge');
    expect(page.textContent).not.toMatch(/drawer|C[1-8]\b/i);
  });

  it('keeps the filters of this tab, also when the address says nothing', async () => {
    await open(COLLECTION, '?view=grid&brand=Sabian&sort=NAME');
    await TestBed.inject(Router).navigateByUrl('/catalogo');
    TestBed.inject(HttpTestingController)
      .match(() => true)
      .forEach((each) => each.flush([]));
    await harness.navigateByUrl('/catalogo/platillos');
    page = harness.routeNativeElement!;
    http
      .match(() => true)
      .forEach((each) => each.flush(each.request.url === GIFTS ? [] : COLLECTION));
    await harness.fixture.whenStable();
    expect(url()).toBe('/catalogo/platillos?brand=Sabian&sort=NAME');
    expect(page.querySelectorAll('.cymbal:not(.shadow)')).toHaveLength(1);
  });

  it('drops the price limits with the currency, and nothing else', async () => {
    await open(COLLECTION, '?view=grid&brand=Sabian&currency=USD&max=3000');
    await useLanguage('es');
    await harness.fixture.whenStable();
    expect(url()).toBe('/catalogo/platillos?brand=Sabian&view=grid');
  });

  it('starts all over when the case is closed', async () => {
    await open(COLLECTION, '?brand=Zildjian&sort=SMALLEST');
    await press('Close the case');
    // The lid comes down first, and the search is still there.
    expect(page.querySelector('.scene')!.className).toBe('scene closed closing lidded');
    expect(url()).toContain('brand=Zildjian');
    await vi.waitFor(() => expect(url()).toBe('/catalogo'), 3000);
    expect(JSON.parse(sessionStorage.getItem('fuzz-showroom')!)).toMatchObject({
      catalog: {},
      opened: false,
    });
    http.match(() => true).forEach((each) => each.flush([]));
  });

  describe('with a gift', () => {
    const object = () => page.querySelector<HTMLButtonElement>('cv-gift-find .object');
    const message = () => page.querySelector('cv-gift-find .message')?.textContent ?? '';

    async function pickUp(): Promise<TestRequest> {
      object()!.click();
      await vi.waitFor(() => harness.fixture.detectChanges());
      return http.expectOne({ method: 'POST', url: `${GIFTS}/g1/discover` });
    }

    async function answered(): Promise<void> {
      await vi.waitFor(async () => {
        await harness.fixture.whenStable();
        expect(message()).not.toBe('');
      });
    }

    it('shows it in its place, and says nothing before it is picked up', async () => {
      await open(COLLECTION, '', [gift()]);
      // Under the lid it can't be reached.
      expect(page.querySelector('.hit')).toBeNull();
      page.querySelector<HTMLButtonElement>('.opener')!.click();
      await harness.fixture.whenStable();
      const drawn = page.querySelector('[data-gift]')!;
      expect(drawn.querySelector('image')!.getAttribute('href')).toBe('/gifts/pick.svg');
      expect(page.querySelector('.hit')!.getAttribute('aria-label')).toBe(
        'Empty. Something small lies here',
      );
      expect(page.textContent).not.toContain('Plumilla');
    });

    it('is only found once the server says so, and is not announced twice', async () => {
      await open(COLLECTION, '?look=1-1', [gift()]);
      expect(message()).toBe('');
      const sent = await pickUp();
      expect(message()).toBe('');
      sent.flush({ code: 'FUZZ-ABCDE', heldUntil: '2099-01-02T12:00:00Z' });
      await answered();
      expect(message()).toContain('You found a gift: Plumilla!');
      expect(message()).toContain('FUZZ-ABCDE');
      expect(message()).toContain('when you buy a cymbal');
      await press('Close');
      expect(message()).toBe('');
      object()!.click();
      await harness.fixture.whenStable();
      expect(message()).toContain('Your gift: Plumilla');
      expect(message()).not.toContain('You found');
      http.expectNone(`${GIFTS}/g1/discover`);
    });

    it('is honest when somebody else was faster', async () => {
      await open(COLLECTION, '?look=1-1', [gift()]);
      (await pickUp()).flush(
        { code: 'gift_unavailable', detail: 'This gift is no longer available' },
        { status: 409, statusText: 'Conflict' },
      );
      await answered();
      expect(message()).toContain('no longer available');
      expect(message()).not.toContain('You found');
      expect(object()).toBeNull();
      await press('Close');
      expect(page.querySelector('cv-gift-find, [data-gift]')).toBeNull();
    });

    it('stays when the shop only asks to wait', async () => {
      await open(COLLECTION, '?look=1-1', [gift()]);
      (await pickUp()).flush(
        { code: 'gift_busy', detail: 'Try again in a minute' },
        { status: 409, statusText: 'Conflict' },
      );
      await answered();
      expect(message()).toContain('Try again in a minute');
      expect(object()).not.toBeNull();
    });
  });

  it('keeps every letter while the router is still busy', async () => {
    await open(COLLECTION, '?view=grid');
    const text = page.querySelector<HTMLInputElement>('#wish-text')!;
    for (const written of ['s', 'sa', 'sab']) {
      text.value = written;
      text.dispatchEvent(new Event('input'));
    }
    await harness.fixture.whenStable();
    expect(text.value).toBe('sab');
    expect(cards()).toEqual(['c']);
    expect(url()).toContain('q=sab');
  });

  it('shows many cymbals page by page', async () => {
    await open(
      Array.from({ length: 30 }, (_, i) => exhibit(`${i}`)),
      '?view=grid',
    );
    expect(cards()).toHaveLength(24);
    const scroll = vi.spyOn(window, 'scrollTo').mockReturnValue();
    await press('Next');
    expect(scroll).toHaveBeenCalled();
    expect(cards()).toHaveLength(6);
    expect(url()).toContain('page=2');
  });

  it('offers a way out when nothing is found', async () => {
    await open(COLLECTION, '?view=grid&q=sabian&size=14');
    expect(page.textContent).toContain('No cymbal fits.');
    await press('Any size (1)');
    expect(cards()).toEqual(['c']);
  });

  it('is honest when there is nothing on show', async () => {
    await open([]);
    expect(page.textContent).toContain('There is nothing on show yet.');
  });
});

describe('ExhibitPage', () => {
  async function open(
    one: Exhibit,
    more: object = {},
    contact: ShopContact = { whatsapp: null, messenger: null },
    gifts: Gift[] = [],
  ): Promise<HTMLElement> {
    const fixture = TestBed.createComponent(ExhibitPage);
    fixture.componentRef.setInput('id', one.id);
    fixture.detectChanges();
    http.expectOne(`/api/showroom/cymbals/${one.id}`).flush({
      exhibit: one,
      alloy: null,
      weightGrams: null,
      productionYear: null,
      finish: null,
      backCutOut: false,
      photos: [],
      stage: null,
      sounds: [],
      description: null,
      offerUrl: null,
      defects: [],
      ...more,
    });
    // The contact is only asked for once the cymbal is shown.
    await vi.waitFor(() => {
      fixture.detectChanges();
      http.expectOne('/api/showroom/contact').flush(contact);
      http.expectOne(GIFTS).flush(gifts);
    });
    // A cymbal for sale also asks whether the shop takes offers on it.
    for (const asked of http.match(`/api/showroom/cymbals/${one.id}/offers`)) {
      asked.flush({ open: false, answerDays: 3 });
    }
    await fixture.whenStable();
    return fixture.nativeElement;
  }

  async function failing(status: number): Promise<HTMLElement> {
    const fixture = TestBed.createComponent(ExhibitPage);
    fixture.componentRef.setInput('id', 'nope');
    fixture.detectChanges();
    http
      .expectOne('/api/showroom/cymbals/nope')
      .flush({ detail: 'Failed to convert' }, { status, statusText: 'No' });
    await fixture.whenStable();
    return fixture.nativeElement;
  }

  it('explains a wrong link, and only offers to try again where that can help', async () => {
    for (const status of [400, 404]) {
      const page = await failing(status);
      expect(page.querySelector('h1')!.textContent).toBe('We can’t find this cymbal');
      expect(page.textContent).not.toContain('Failed to convert');
      expect(page.textContent).not.toContain('Try again');
    }
    const broken = await failing(500);
    expect(broken.querySelector('h1')).toBeNull();
    expect(broken.textContent).toContain('Try again');
  });

  it('tells the browser tab which cymbal it is, until it is left', async () => {
    const { name } = TestBed.inject(PageSubject);
    await open(COLLECTION[0]);
    expect(name()).toBe('Zildjian K Crash a 18″');
    TestBed.resetTestingModule();
    expect(name()).toBeNull();
  });

  it('leads to the offer only when the cymbal is for sale there', async () => {
    const offerUrl = 'https://www.facebook.com/marketplace/item/1';
    const offered = await open(COLLECTION[2], { offerUrl });
    expect(offered.querySelector('a[target=_blank]')!.getAttribute('href')).toBe(offerUrl);
    const kept = await open(COLLECTION[0]);
    expect(kept.querySelector('a[target=_blank]')).toBeNull();
    expect(kept.textContent).toContain('Not for sale');
  });

  it('begins with the picture from the studio, and not twice with the same front', async () => {
    const pictures = (page: HTMLElement) =>
      [...page.querySelectorAll('button[aria-pressed] > img')].map((each) =>
        each.getAttribute('src')!.replace(/^.*cymbals\/a\//, ''),
      );
    const stage = { photo: 'h1', x: 0.1, y: 0.1, width: 0.8, height: 0.6 };
    const more = { photos: ['h1', 'p2'], backCutOut: true };
    const [plain, studio] = [
      await open(COLLECTION[0], more),
      await open(COLLECTION[0], { ...more, stage }),
    ];
    expect(pictures(plain)).toHaveLength(4);
    expect(pictures(plain)[0]).toContain('front');
    expect(pictures(studio)).toHaveLength(3);
    expect(pictures(studio)[0]).toContain('h1');
    expect(pictures(studio).at(-1)).toContain('back');
  });

  it('writes to the shop about exactly this cymbal', async () => {
    const page = await open(COLLECTION[0], {}, { whatsapp: '5215550001111', messenger: 'fuzz' });
    const links = [...page.querySelectorAll<HTMLAnchorElement>('cv-contact-buttons a')].map(
      (each) => new URL(each.href),
    );
    expect(links.map((each) => each.host + each.pathname)).toEqual([
      'wa.me/5215550001111',
      'm.me/fuzz',
    ]);
    for (const link of links) {
      expect(link.searchParams.get('text')).toBe(
        `Hi, I'm interested in the cymbal Zildjian K Crash a, 18″. Could you tell me more? ${location.origin}/catalogo/a`,
      );
    }
  });

  it('tells the shop which gift was found', async () => {
    const page = await open(COLLECTION[0], {}, { whatsapp: '5215550001111', messenger: null }, [
      gift(),
      gift({ id: 'g2', claim: { code: 'FUZZ-ABCDE', heldUntil: null } }),
    ]);
    const link = page.querySelector<HTMLAnchorElement>('cv-contact-buttons a')!;
    expect(new URL(link.href).searchParams.get('text')).toMatch(
      /\/catalogo\/a My gift code: FUZZ-ABCDE$/,
    );
  });

  it('has no buttons that lead nowhere, and none for what is sold', async () => {
    const both = { whatsapp: '5215550001111', messenger: 'fuzz' };
    expect((await open(COLLECTION[0])).querySelector('cv-contact-buttons a')).toBeNull();
    const sold = await open(COLLECTION[3], {}, both);
    expect(sold.querySelector('cv-contact-buttons a')).toBeNull();
    const whatsapp = await open(COLLECTION[0], {}, { ...both, messenger: null });
    expect(whatsapp.querySelectorAll('cv-contact-buttons a')).toHaveLength(1);
  });

  it('can be shared, also when it is sold or not for sale', async () => {
    for (const one of [COLLECTION[0], COLLECTION[2], COLLECTION[3]]) {
      const page = await open(one);
      expect(page.querySelector('.title cv-share-button button')!.textContent!.trim()).toBe(
        'Share',
      );
    }
  });

  it('lists the damage that the owner recorded', async () => {
    const page = await open(COLLECTION[0], {
      defects: [
        { type: 'LOGO_WEAR', description: 'Scratches across the logo' },
        { type: 'DENT', description: null },
      ],
    });
    const items = [...page.querySelectorAll('.defects li')].map((each) =>
      [...each.children].map((part) => part.textContent!.trim()),
    );
    expect(items).toEqual([['Logo wear', 'Scratches across the logo'], ['Dent']]);
    expect(page.querySelector('.defects h2')!.textContent).toContain('Wear and damage');
  });

  it('says nothing about damage where none was recorded', async () => {
    const page = await open(COLLECTION[0]);
    expect(page.querySelector('.defects')).toBeNull();
  });

  it('shows only sides that were photographed', async () => {
    const page = await open(COLLECTION[0], { photos: ['p1'] });
    expect(
      [...page.querySelectorAll('ul button')].map((each) => each.getAttribute('aria-label')),
    ).toEqual(['Front', 'Photo 1']);
  });
});
