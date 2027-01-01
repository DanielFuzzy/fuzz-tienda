import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { MyOrderPage } from '../showroom/my-order-page';
import { OrderPage } from './order-page';
import { AdminOrder, AdminOrders, Order, turnsOf } from './orders.api';
import { OrdersPage } from './orders-page';

const order = (more: Partial<Order> = {}): Order => ({
  id: 'o1',
  number: 'FT-23456789',
  test: false,
  status: 'PENDING',
  payment: 'OPEN',
  createdAt: '2026-12-31T10:00:00Z',
  paidAt: null,
  lines: [
    { cymbalId: 'c1', name: 'K Ride 20″', price: { amount: 2500, currency: 'MXN' }, photoId: null },
  ],
  subtotal: { amount: 2500, currency: 'MXN' },
  shipping: null,
  tax: null,
  total: { amount: 2500, currency: 'MXN' },
  refunded: null,
  address: [],
  shipment: null,
  ...more,
});

const forAdmins = (one: Order, more: Partial<AdminOrder> = {}): AdminOrder => ({
  order: one,
  contact: { email: 'ana@example.com', name: 'Ana', language: 'es' },
  delivery: { name: null, phone: null, address: [] },
  problem: null,
  dispute: null,
  paymentId: 'pi_1',
  ...more,
});

describe('Orders', () => {
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => vi.useRealTimers());

  it('does not take coming back from Stripe for a payment, and asks until it knows', async () => {
    vi.useFakeTimers();
    const fixture = TestBed.createComponent(MyOrderPage);
    fixture.componentRef.setInput('id', 'o1');
    const page = fixture.nativeElement as HTMLElement;
    const show = async (ms = 0) => {
      await vi.advanceTimersByTimeAsync(ms);
      fixture.detectChanges();
      return page.textContent!.replace(/\s+/g, ' ');
    };
    await show();
    http.expectOne('/api/me/orders/o1').flush(order());
    const waiting = await show();
    expect(waiting).toContain('We are confirming your payment');
    expect(waiting).not.toContain('Thank you!');
    expect(waiting).toContain('Not included, to be agreed');

    await show(3100);
    http
      .expectOne('/api/me/orders/o1')
      .flush(order({ payment: 'PAID', status: 'CONFIRMED', paidAt: '2026-12-31T10:05:00Z' }));
    expect(await show()).toContain('Thank you! Your order is paid');
    http.expectOne('/api/showroom/contact').flush({ whatsapp: '5215500000000', messenger: null });
    expect(await show()).toContain('Do you need a factura?');
    expect(page.querySelector<HTMLAnchorElement>('cv-factura-note a')!.href).toContain(
      'FT-23456789',
    );
    await show(10_000);
    http.expectNone('/api/me/orders/o1');
  });

  it('tells the owner what needs a look and why nobody can pay', async () => {
    const fixture = TestBed.createComponent(OrdersPage);
    fixture.detectChanges();
    http.expectOne('/api/orders').flush({
      mode: 'LIVE_NOT_APPROVED',
      emails: false,
      orders: [forAdmins(order(), { problem: 'AMOUNT_DIFFERS' }), forAdmins(order({ test: true }))],
    });
    await vi.waitFor(() => {
      fixture.detectChanges();
      http.expectOne((each) => each.url.startsWith('/api/media/covers')).flush([]);
    });
    await fixture.whenStable();
    fixture.detectChanges();
    const text = (fixture.nativeElement as HTMLElement).textContent;
    expect(text).toContain('selling is not approved');
    expect(text).toContain('Emails about orders don’t go out yet');
    expect(text).toContain('Needs a look');
    expect(text).toContain('Test');
  });

  const sold = (id: string, name: string, more: Partial<Order> = {}) =>
    order({
      id,
      number: `FT-${id}`,
      payment: 'PAID',
      status: 'CONFIRMED',
      lines: [{ cymbalId: `c-${id}`, name, price: { amount: 1, currency: 'MXN' }, photoId: null }],
      ...more,
    });
  const shipment = { carrier: null, tracking: null, trackingUrl: null, shippedAt: '2026-12-31' };

  it('knows what has to be done, and when it is over', () => {
    const all = [
      forAdmins(sold('ship', 'A')),
      forAdmins(sold('test', 'B', { test: true })),
      forAdmins(sold('sent', 'C', { shipment })),
      forAdmins(sold('back', 'D', { status: 'REFUNDED' }), { problem: 'CYMBAL_NOT_AVAILABLE' }),
      forAdmins(sold('look', 'E'), { problem: 'AMOUNT_DIFFERS' }),
      forAdmins(sold('bank', 'F', { shipment }), { dispute: 'OPEN' }),
      forAdmins(order({ id: 'unpaid' })),
    ];
    const ids = (mode: AdminOrders['mode']) => {
      const { toShip, toLookAt } = turnsOf({ mode, emails: true, orders: all });
      return [toShip, toLookAt].map((each) => each.map((one) => one.order.id));
    };
    expect(ids('LIVE')).toEqual([['ship'], ['look', 'bank']]);
    expect(ids('TEST')).toEqual([
      ['ship', 'test'],
      ['look', 'bank'],
    ]);
  });

  it('starts with what has to be sent, and finds the others', async () => {
    const fixture = TestBed.createComponent(OrdersPage);
    fixture.detectChanges();
    http.expectOne('/api/orders').flush({
      mode: 'LIVE',
      emails: true,
      orders: [
        forAdmins(sold('1', 'K Ride 20″')),
        forAdmins(sold('2', 'Années Crash', { shipment })),
      ],
    });
    await vi.waitFor(() => {
      fixture.detectChanges();
      http
        .expectOne('/api/media/covers?cymbalIds=c-1,c-2')
        .flush([{ cymbalId: 'c-1', thumbnail: '/thumb.webp' }]);
    });
    await fixture.whenStable();
    const page = fixture.nativeElement as HTMLElement;
    const numbers = () =>
      [...page.querySelectorAll('li a')].map((each) =>
        each.getAttribute('href')!.split('/').at(-1),
      );
    const look = async (show: string, q: string) => {
      fixture.componentRef.setInput('show', show);
      fixture.componentRef.setInput('q', q);
      await fixture.whenStable();
    };
    expect(numbers()).toEqual(['1']);
    expect(page.querySelector('li img')!.getAttribute('src')).toBe('/thumb.webp');
    expect(page.querySelector('[aria-pressed=true]')!.textContent.trim()).toBe('To ship (1)');
    await look('all', 'annees ana');
    expect(numbers()).toEqual(['2']);
    expect(page.querySelector('li img')!.getAttribute('src')).toBe('/case/cymbal-face.webp');
    await look('look', '');
    expect(page.querySelector('li')!.textContent).toBe('No orders here.');
    await look('nonsense', '');
    expect(numbers()).toEqual(['1']);
  });

  it('warns the owner when Stripe found no tax', async () => {
    const fixture = TestBed.createComponent(OrderPage);
    fixture.componentRef.setInput('id', 'o1');
    fixture.detectChanges();
    http.expectOne('/api/orders/o1').flush(forAdmins(order({ payment: 'PAID', tax: 0 })));
    await fixture.whenStable();
    fixture.detectChanges();
    const text = (fixture.nativeElement as HTMLElement).textContent;
    expect(text).toContain('Stripe found no tax in this order');
    expect(text).not.toContain('IVA included');
  });

  it('shows a dispute, and sends nothing that was refunded', async () => {
    const fixture = TestBed.createComponent(OrderPage);
    fixture.componentRef.setInput('id', 'o1');
    fixture.detectChanges();
    http.expectOne('/api/orders/o1').flush(
      forAdmins(order({ payment: 'PAID', status: 'REFUNDED', refunded: 2500 }), {
        dispute: 'OPEN',
      }),
    );
    await fixture.whenStable();
    fixture.detectChanges();
    const page = fixture.nativeElement as HTMLElement;
    expect(page.textContent).toContain('bank disputes this payment');
    expect(page.textContent).toContain('All of it was refunded');
    expect(page.querySelector('form')).toBeNull();
  });

  it('marks a paid order as shipped', async () => {
    const fixture = TestBed.createComponent(OrderPage);
    fixture.componentRef.setInput('id', 'o1');
    fixture.detectChanges();
    http.expectOne('/api/orders/o1').flush(forAdmins(order({ payment: 'PAID' })));
    await fixture.whenStable();
    fixture.detectChanges();
    const page = fixture.nativeElement as HTMLElement;
    page.querySelector<HTMLInputElement>('#carrier')!.value = 'Estafeta';
    page.querySelector<HTMLInputElement>('#tracking')!.value = ' MX-1 ';
    page.querySelector('form')!.dispatchEvent(new Event('submit', { cancelable: true }));
    const sent = http.expectOne({ method: 'POST', url: '/api/orders/o1/shipment' });
    expect(sent.request.body).toEqual({ carrier: 'Estafeta', tracking: 'MX-1', trackingUrl: '' });
    sent.flush(null);
  });
});
