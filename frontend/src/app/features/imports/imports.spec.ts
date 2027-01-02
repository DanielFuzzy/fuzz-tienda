import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Type } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { ImportList } from './import-list';
import { ImportPage } from './import-page';
import { CostsView, ImportStep, ImportView, NO_COSTS, STEPS, expectedOf } from './imports.api';
import { NewImportPage } from './new-import-page';

const none: CostsView = {
  ...NO_COSTS,
  toEbay: null,
  toEstafeta: null,
  total: null,
  complete: false,
};
const expected: CostsView = {
  price: 49.95,
  shipping: 14.95,
  salesTax: 5.35,
  fee: 13,
  importTax: 0,
  iva: 2.08,
  other: null,
  toEbay: 70.25,
  toEstafeta: 15.08,
  total: 85.33,
  complete: true,
};

function purchase(step: ImportStep, more: Partial<ImportView> = {}): ImportView {
  const at = STEPS.indexOf(step);
  return {
    id: 'i1',
    offerId: null,
    name: 'Planet Z',
    orderNumber: null,
    note: null,
    step,
    next: STEPS[at + 1] ?? null,
    waitingFor: 'ESTAFETA',
    open: true,
    steps: STEPS.slice(0, at + 1).map((each) => ({ step: each, on: '2026-01-02' })),
    expected,
    paid: { ...none, price: 49.95, shipping: 14.95, salesTax: 5.35, toEbay: 70.25, total: 70.25 },
    numbers: { carrier: null, tracking: null, operation: null, estafeta: null },
    receipt: { askedOn: null, sentOn: null },
    freeUntil: null,
    answerBy: null,
    cymbal: null,
    cancellation: null,
    version: 3,
    ...more,
  };
}

describe('purchases from the United States', () => {
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
  });

  async function show<T>(page: Type<T>, inputs: Record<string, unknown> = {}) {
    const fixture = TestBed.createComponent(page);
    for (const [name, value] of Object.entries(inputs)) {
      fixture.componentRef.setInput(name, value);
    }
    fixture.detectChanges();
    return fixture;
  }

  async function open(one: ImportView) {
    const fixture = await show(ImportPage, { id: 'i1' });
    http.expectOne('/api/imports/i1').flush(one);
    await fixture.whenStable();
    return fixture;
  }

  const textOf = (fixture: ComponentFixture<unknown>) =>
    (fixture.nativeElement as HTMLElement).textContent!.replace(/\s+/g, ' ');
  const press = (fixture: ComponentFixture<unknown>, label: string) =>
    [...(fixture.nativeElement as HTMLElement).querySelectorAll('button')]
      .find((each) => each.textContent!.trim() === label)!
      .click();
  const type = (fixture: ComponentFixture<unknown>, selector: string, value: string) => {
    const field = (fixture.nativeElement as HTMLElement).querySelector<HTMLInputElement>(selector)!;
    field.value = value;
    field.dispatchEvent(new Event('input', { bubbles: true }));
  };
  const settled = () => new Promise((done) => setTimeout(done));

  it('records the next step with one click', async () => {
    const fixture = await open(purchase('BOUGHT', { waitingFor: 'SELLER' }));
    expect(textOf(fixture)).toContain('Next: the seller sends it to Laredo');
    press(fixture, 'The seller has sent it');
    const sent = http.expectOne('/api/imports/i1/steps');
    expect(sent.request.body).toMatchObject({ version: 3, step: 'SHIPPED', charges: null });
    expect(sent.request.body.on).toMatch(/^\d{4}-\d\d-\d\d$/);
    sent.flush(null);
    await settled();
    fixture.detectChanges();
    http.expectOne('/api/imports/i1').flush(purchase('SHIPPED', { waitingFor: 'CARRIER' }));
    await fixture.whenStable();
    expect(textOf(fixture)).toContain('Next: it arrives at Estafeta in Laredo');
  });

  it('keeps what Estafeta charges apart from the quote until the owner enters it', async () => {
    const fixture = await open(purchase('IN_LAREDO'));
    const fee = () =>
      (fixture.nativeElement as HTMLElement).querySelector<HTMLInputElement>('#fee')!;
    expect(fee().value).toBe('');
    press(fixture, 'This is what Estafeta charges');
    http.expectNone('/api/imports/i1/steps');
    press(fixture, 'Fill in the amounts of the quote');
    type(fixture, '#fee', '24');
    press(fixture, 'This is what Estafeta charges');
    const sent = http.expectOne('/api/imports/i1/steps');
    expect(sent.request.body.charges).toEqual({ fee: 24, importTax: 0, iva: 2.08, other: null });
  });

  it('asks for the receipt first when Estafeta did', async () => {
    const fixture = await open(
      purchase('IN_LAREDO', {
        waitingFor: 'OWNER',
        receipt: { askedOn: '2026-01-03', sentOn: null },
      }),
    );
    expect(textOf(fixture)).toContain('Your turn');
    expect((fixture.nativeElement as HTMLElement).querySelector('#fee')).toBeNull();
    press(fixture, 'I have sent the receipt');
    expect(http.expectOne('/api/imports/i1/receipt/sent').request.method).toBe('PUT');
  });

  it('says how much to pay, and how far it is from the quote', async () => {
    const fixture = await open(
      purchase('CHARGED', {
        waitingFor: 'OWNER',
        paid: { ...expected, fee: 24, iva: 3.84, toEstafeta: 27.84, total: 98.09 },
        freeUntil: '2026-01-16',
        answerBy: '2026-01-31',
      }),
    );
    expect(textOf(fixture)).toContain('Next: pay Estafeta $27.84');
    expect(textOf(fixture)).toContain('+$12.76');
    expect(textOf(fixture)).toContain('Pay by 31 Jan 2026');
  });

  it('only links a cymbal whose purchase is recorded already', async () => {
    const fixture = await show(ImportPage, { id: 'i1' });
    http
      .expectOne('/api/imports/i1')
      .flush(purchase('DELIVERED', { waitingFor: 'OWNER', paid: { ...expected } }));
    // Not stable before the cymbals to choose from are here.
    await settled();
    fixture.detectChanges();
    http
      .expectOne((each) => each.url === '/api/cymbals')
      .flush({
        items: [
          {
            id: 'c1',
            manufacturerName: 'Zildjian',
            productLine: 'Planet Z',
            modelName: 'Crash Ride',
            diameterInches: 18,
            nickname: null,
          },
        ],
        total: 1,
      });
    await fixture.whenStable();
    press(fixture, 'Zildjian Planet Z Crash Ride 18″');
    await fixture.whenStable();
    press(fixture, 'This is the cymbal');
    const first = http.expectOne('/api/imports/i1/cymbal');
    expect(first.request.body).toMatchObject({ cymbalId: 'c1', onlyLink: false });
    first.flush(
      { code: 'import_purchase_exists', detail: 'This cymbal already has a purchase' },
      { status: 409, statusText: 'Conflict' },
    );
    await settled();
    await fixture.whenStable();
    press(fixture, 'Only link it, without a second purchase');
    expect(http.expectOne('/api/imports/i1/cymbal').request.body.onlyLink).toBe(true);
  });

  it('begins with the amounts of the find and never with its title', async () => {
    const fixture = await show(NewImportPage, { offer: 'o1' });
    const money = (amount: number) => ({ amount, currency: 'USD' });
    http.expectOne('/api/imports').flush([]);
    http.expectOne('/api/marketwatch/opportunities/o1').flush({
      offer: {
        id: 'o1',
        title: 'ZILDJIAN planet z!!',
        quote: {
          total: money(85.33),
          price: money(49.95),
          shipping: money(14.95),
          salesTax: money(5.35),
          fee: money(13),
          importTax: money(0),
          iva: money(2.08),
        },
      },
    });
    await fixture.whenStable();
    expect(textOf(fixture)).toContain('The quote expects $85.33 in total');
    press(fixture, 'Start to follow it');
    http.expectNone({ method: 'POST', url: '/api/imports' });
    type(fixture, '#import-name', 'Planet Z 18');
    type(fixture, '#import-salesTax', '');
    press(fixture, 'Start to follow it');
    const sent = http.expectOne({ method: 'POST', url: '/api/imports' });
    expect(sent.request.body).toMatchObject({
      offerId: 'o1',
      name: 'Planet Z 18',
      expected: { salesTax: 5.35, fee: 13 },
      paid: { price: 49.95, shipping: 14.95, salesTax: null, fee: null },
    });
  });

  it('begins with the cost at the price that the seller accepted', async () => {
    const fixture = await show(NewImportPage, { offer: 'o1' });
    const money = (amount: number) => ({ amount, currency: 'USD' });
    http.expectOne('/api/imports').flush([]);
    http.expectOne('/api/marketwatch/opportunities/o1').flush({
      offer: {
        id: 'o1',
        quote: { total: money(139), price: money(75) },
        proposal: { amount: money(50), answer: 'ACCEPTED' },
      },
    });
    await new Promise((done) => setTimeout(done, 5));
    fixture.detectChanges();
    http
      .expectOne('/api/marketwatch/opportunities/o1/quote?price=50')
      .flush({ total: money(80.95), price: money(50), shipping: money(14.95), fee: money(16) });
    await fixture.whenStable();
    expect(textOf(fixture)).toContain('The quote expects $80.95 in total');
    const price = (fixture.nativeElement as HTMLElement).querySelector('#import-price');
    expect((price as HTMLInputElement).value).toBe('50');
  });

  it('points to the purchase when the find is followed already', async () => {
    const fixture = await show(NewImportPage, { offer: 'o1' });
    http.expectOne('/api/imports').flush([purchase('SHIPPED', { offerId: 'o1' })]);
    http.expectOne('/api/marketwatch/opportunities/o1').flush({ offer: { id: 'o1' } });
    await fixture.whenStable();
    expect(textOf(fixture)).toContain('You are following this purchase already.');
    expect((fixture.nativeElement as HTMLElement).querySelector('form')).toBeNull();
  });

  it('lists first what waits for the owner', async () => {
    const fixture = await show(ImportList);
    http
      .expectOne('/api/imports')
      .flush([
        purchase('PAID', { id: 'a', name: 'Waiting' }),
        purchase('CHARGED', { id: 'b', name: 'Mine', waitingFor: 'OWNER' }),
        purchase('REGISTERED', { id: 'c', name: 'Over', open: false, waitingFor: 'NOBODY' }),
      ]);
    await fixture.whenStable();
    const names = () =>
      [...(fixture.nativeElement as HTMLElement).querySelectorAll('li a')].map((each) =>
        each.textContent!.trim(),
      );
    expect(names()).toEqual(['Mine', 'Waiting']);
    press(fixture, 'Also finished and cancelled: 1');
    await fixture.whenStable();
    expect(names()).toEqual(['Mine', 'Waiting', 'Over']);
  });

  it('expects nothing from a quote without a total', () => {
    expect(expectedOf(null)).toBeNull();
    expect(expectedOf({ total: null } as never)).toBeNull();
  });
});
