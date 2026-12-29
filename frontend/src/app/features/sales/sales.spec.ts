import { provideHttpClient, withXhr } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { CymbalSales } from './cymbal-sales';
import { ListingPage } from './listing-page';
import { SalesPage } from './sales-page';
import { Listing, ListingDetail, Sale, SellingSetup, askingPrice, isComplete } from './sales.api';
import { SetupPage } from './setup-page';

const LISTING: Listing = {
  id: 'l1',
  cymbal: { id: 'c1', displayName: 'Meinl HCS Ride 20″', archived: false },
  status: 'DRAFT',
  content: {
    title: 'Meinl HCS Ride 20"',
    description: 'Condition: Good',
    price: null,
    category: 'Musical Instruments',
    condition: 'GOOD',
    location: null,
    photos: ['p1', 'p2'],
  },
  inReportingCurrency: null,
  url: null,
  createdAt: '2026-12-25T10:00:00Z',
  updatedAt: '2026-12-25T10:00:00Z',
  exportedAt: null,
  publishedAt: null,
  next: ['REMOVED'],
  editable: true,
  arrival: { onItsWay: false, expectedFrom: null, expectedBy: null, noteCurrent: true },
  soldFor: null,
  version: 0,
};
const DETAIL: ListingDetail = {
  listing: LISTING,
  usablePhotos: ['p1', 'p2', 'p3'],
  condition: {
    grade: 'GOOD',
    assessedOn: '2026-12-01',
    damage: [{ type: 'CRACK', description: '2 cm' }],
  },
  estimate: { amount: { amount: 1500, currency: 'MXN' }, valuedOn: '2026-12-02' },
  cost: null,
  marginPercent: null,
  history: [{ status: 'DRAFT', note: null, at: '2026-12-25T10:00:00Z' }],
};
const SETUP: SellingSetup = {
  location: null,
  category: null,
  marginPercent: null,
  photoFolder: '/Users/ana/Zap',
  template: {
    separator: ',',
    columns: [
      { name: 'title', field: 'TITLE' },
      { name: 'price', field: 'PRICE' },
      { name: 'category', field: 'CATEGORY' },
      { name: 'condition', field: 'CONDITION' },
      { name: 'folder', field: 'PHOTO_FOLDER' },
    ],
  },
};

describe('selling', () => {
  let http: HttpTestingController;
  let page: HTMLElement;
  let fixture: ComponentFixture<unknown>;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(withXhr()), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
  });

  async function answer(url: string, body: object): Promise<void> {
    (await vi.waitFor(() => http.expectOne({ method: 'GET', url }))).flush(body);
  }

  function press(label: string): void {
    [...page.querySelectorAll('button')].find((each) => each.textContent?.includes(label))!.click();
  }

  async function openListing(detail = DETAIL, suggestions: object = []): Promise<void> {
    fixture = TestBed.createComponent(ListingPage);
    fixture.componentRef.setInput('id', 'l1');
    page = fixture.nativeElement;
    fixture.detectChanges();
    await answer('/api/listings/l1', detail);
    await answer('/api/currencies', { reporting: 'USD', known: ['MXN', 'USD'] });
    await answer('/api/cymbals/c1/media', []);
    await answer('/api/cymbals/c1/price-suggestions', suggestions);
    await fixture.whenStable();
  }

  it('suggests a price from the estimate, but the owner has to take it', async () => {
    await openListing();
    const price = page.querySelector<HTMLInputElement>('#listing-price')!;
    expect(price.value).toBe('');
    expect(page.textContent).toContain('Crack (2 cm)');
    press('Use MX$1,650.00');
    await fixture.whenStable();
    expect(price.value).toBe('1650');

    // The first of two photos becomes the second.
    page.querySelector<HTMLButtonElement>('[aria-label="Move photo 2 forward"]')!.click();
    await fixture.whenStable();
    press('Approve for export');
    const saved = http.expectOne({ method: 'PUT', url: '/api/listings/l1' });
    expect(saved.request.body).toMatchObject({
      version: 0,
      price: 1650,
      currency: 'MXN',
      photos: ['p2', 'p1'],
    });
    saved.flush(null);
    const approved = await vi.waitFor(() => http.expectOne('/api/listings/l1/approval'));
    expect(approved.request.body).toEqual({ version: 1 });
  });

  it('adds the margin to the cost only once there is one', async () => {
    const cost = { amount: 1200, currency: 'MXN' };
    await openListing({ ...DETAIL, estimate: null, cost });
    expect(page.textContent).toContain('You paid MX$1,200.00 in total.');
    expect(page.textContent).not.toContain('Use MX$');
    const margin = page.querySelector<HTMLInputElement>('.estimate input')!;
    margin.value = '30';
    margin.dispatchEvent(new Event('input'));
    await fixture.whenStable();
    press('Use MX$1,560.00');
    await fixture.whenStable();
    expect(page.querySelector<HTMLInputElement>('#listing-price')!.value).toBe('1560');
  });

  it('asks to change a published text that is out of date', async () => {
    const arrival = { ...LISTING.arrival, noteCurrent: false };
    const listing: Listing = { ...LISTING, status: 'PUBLISHED', editable: false, arrival };
    await openListing({ ...DETAIL, listing });
    expect(page.textContent).toContain('Change it on Facebook first');
    press('I changed it on Facebook');
    expect(http.expectOne('/api/listings/l1/delivery-note').request.body).toEqual({ version: 0 });
  });

  function type(selector: string, value: string): void {
    const field = page.querySelector<HTMLInputElement>(selector)!;
    field.value = value;
    field.dispatchEvent(new Event('input'));
  }

  it('follows a price that was changed on the marketplace', async () => {
    const price = { amount: 1500, currency: 'MXN' };
    const listing: Listing = {
      ...LISTING,
      status: 'PUBLISHED',
      editable: false,
      next: ['SOLD', 'REMOVED'],
      content: { ...LISTING.content, price },
    };
    await openListing({ ...DETAIL, listing });
    press('I changed the price on Facebook');
    await fixture.whenStable();
    page.querySelector<HTMLInputElement>('#new-price')!.value = '1300';
    press('Save price');
    expect(http.expectOne('/api/listings/l1/price').request.body).toEqual({
      version: 0,
      price: 1300,
      currency: 'MXN',
    });
  });

  it('asks what it was sold for, and never takes the asking price for it', async () => {
    const price = { amount: 1500, currency: 'MXN' };
    const listing: Listing = {
      ...LISTING,
      status: 'PUBLISHED',
      editable: false,
      next: ['SOLD', 'REMOVED'],
      content: { ...LISTING.content, price },
    };
    await openListing({ ...DETAIL, listing });
    press('It is sold');
    await answer('/api/currencies', { reporting: 'MXN', known: ['MXN'] });
    await fixture.whenStable();
    expect(page.querySelector<HTMLInputElement>('#sale-price')!.value).toBe('');
    press('Save sale');
    await fixture.whenStable();
    expect(page.textContent).toContain('Enter more than 0.');
    type('#sale-price', '1350');
    type('#sale-date', '2026-01-10');
    type('#sale-fees', '0');
    await fixture.whenStable();
    press('Save sale');
    expect(http.expectOne('/api/cymbals/c1/sales').request.body).toEqual({
      soldOn: '2026-01-10',
      price: 1350,
      currency: 'MXN',
      fees: 0,
      shipping: null,
      otherCosts: null,
      note: null,
    });
  });

  it('shows sales with what is left, and corrects or removes them', async () => {
    const sale: Sale = {
      id: 's1',
      listingId: 'l1',
      details: {
        soldOn: '2026-01-10',
        price: { amount: 1350, currency: 'MXN' },
        costs: { fees: 50, shipping: null, other: null },
        note: null,
      },
      asked: { amount: 1500, currency: 'MXN' },
      received: 1300,
      costsKnown: false,
      version: 3,
    };
    fixture = TestBed.createComponent(CymbalSales);
    fixture.componentRef.setInput('cymbalId', 'c1');
    page = fixture.nativeElement;
    fixture.detectChanges();
    await answer('/api/cymbals/c1/sales', {
      sales: [sale],
      asked: [{ price: sale.asked, approved: true, at: '2026-01-02T10:00:00Z' }],
      openListing: false,
    });
    await fixture.whenStable();
    expect(page.textContent).toContain('Sold for MX$1,350.00');
    expect(page.textContent).toContain('MX$1,300.00 left after the costs you entered.');
    expect(page.textContent).toContain('You asked MX$1,500.00 at the end.');
    press('Correct');
    await answer('/api/currencies', { reporting: 'USD', known: ['MXN', 'USD'] });
    type('#sale-shipping', '100');
    await fixture.whenStable();
    press('Save sale');
    const saved = http.expectOne({ method: 'PUT', url: '/api/sales/s1' });
    expect(saved.request.body).toMatchObject({
      version: 3,
      currency: 'MXN',
      price: 1350,
      fees: 50,
      shipping: 100,
    });
    saved.flush(null);
    await answer('/api/cymbals/c1/sales', { sales: [sale], asked: [], openListing: false });
    await fixture.whenStable();
    press('Remove');
    await fixture.whenStable();
    press('Remove sale');
    http.expectOne({ method: 'DELETE', url: '/api/sales/s1?version=3' });
  });

  it('fills an empty price from the suggestion, and leaves one that is there', async () => {
    const suggestion = { price: 1200 };
    const suggested = [
      {
        market: 'MEXICO',
        currency: 'MXN',
        prices: [],
        suggestions: [{ suggestion, decision: null }],
      },
      { market: 'UNITED_STATES', currency: 'USD', prices: [], suggestions: [] },
    ];
    await openListing(DETAIL, suggested);
    const price = () => page.querySelector<HTMLInputElement>('#listing-price')!.value;
    expect(price()).toBe('1200');
    expect(page.textContent).toContain('The price suggested for this cymbal is MX$1,200.00.');
    fixture.destroy();

    const rejected = { kind: 'REJECTED', approved: null };
    await openListing(DETAIL, [
      { ...suggested[0], suggestions: [{ suggestion, decision: rejected }] },
    ]);
    expect(price()).toBe('');
    fixture.destroy();

    const content = { ...LISTING.content, price: { amount: 999, currency: 'MXN' } };
    await openListing({ ...DETAIL, listing: { ...LISTING, content } }, suggested);
    expect(price()).toBe('999');
    press('Use MX$1,200.00');
    await fixture.whenStable();
    expect(price()).toBe('1200');
  });

  it('keeps what was typed when the approval is refused', async () => {
    await openListing();
    const title = page.querySelector<HTMLInputElement>('#listing-title')!;
    title.value = 'Better title';
    title.dispatchEvent(new Event('input'));
    await fixture.whenStable();
    press('Approve for export');
    http.expectOne({ method: 'PUT', url: '/api/listings/l1' }).flush(null);
    (await vi.waitFor(() => http.expectOne('/api/listings/l1/approval'))).flush(
      { detail: 'Enter the price you are asking' },
      { status: 422, statusText: 'Unprocessable' },
    );
    const content = { ...LISTING.content, title: 'Better title' };
    await answer('/api/listings/l1', { ...DETAIL, listing: { ...LISTING, content, version: 1 } });
    await vi.waitFor(async () => {
      await fixture.whenStable();
      expect(page.querySelector('[role=alert]')?.textContent).toContain('Enter the price');
    });
    expect(title.value).toBe('Better title');
  });

  it('exports what is approved and explains why it was refused', async () => {
    fixture = TestBed.createComponent(SalesPage);
    page = fixture.nativeElement;
    fixture.detectChanges();
    const approved: Listing = { ...LISTING, id: 'l2', status: 'READY' };
    const exported: Listing = { ...LISTING, id: 'l3', status: 'EXPORTED' };
    await answer('/api/listings', [LISTING, approved, exported]);
    await answer('/api/sales/setup', SETUP);
    await answer('/api/price-suggestions/waiting', []);
    await answer('/api/media/covers?cymbalIds=c1', []);
    await fixture.whenStable();
    expect(page.querySelectorAll('input[type=checkbox]')).toHaveLength(2);
    press('Download for ZapLister');
    const sent = http.expectOne('/api/listings/export');
    expect(sent.request.body).toEqual({ listings: ['l2'] });
    sent.flush(new Blob(['{"detail":"One of the photos is no longer there"}']), {
      status: 422,
      statusText: 'Unprocessable',
    });
    await answer('/api/listings', [LISTING, approved, exported]);
    await vi.waitFor(async () => {
      await fixture.whenStable();
      expect(page.querySelector('[role=alert]')?.textContent).toContain('no longer there');
    });
  });

  it('uses each content for one column only', async () => {
    fixture = TestBed.createComponent(SetupPage);
    page = fixture.nativeElement;
    fixture.detectChanges();
    await answer('/api/sales/setup', SETUP);
    await fixture.whenStable();
    const second = page.querySelector<HTMLSelectElement>('#column-1')!;
    second.value = 'TITLE';
    second.dispatchEvent(new Event('change'));
    await fixture.whenStable();
    expect(page.textContent).toMatch(/No column yet for:\s+Price\s*\./);
    press('Save the setup');
    const { template } = http.expectOne({ method: 'PUT', url: '/api/sales/setup' }).request.body;
    expect(template.columns[0].field).toBeNull();
    expect(template.columns[1].field).toBe('TITLE');
  });

  it('knows when a setup is complete and rounds prices', () => {
    expect(isComplete(SETUP)).toBe(true);
    expect(isComplete({ ...SETUP, photoFolder: null })).toBe(false);
    expect(askingPrice(1499.5, 10)).toBe(1649);
    expect(askingPrice(100, 0)).toBe(100);
  });
});
