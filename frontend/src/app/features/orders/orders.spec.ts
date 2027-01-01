import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { MyOrderPage } from '../showroom/my-order-page';
import { OrderPage } from './order-page';
import { AdminOrder, Order } from './orders.api';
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
      orders: [forAdmins(order({ test: true }), { problem: 'AMOUNT_DIFFERS' })],
    });
    await fixture.whenStable();
    fixture.detectChanges();
    const text = (fixture.nativeElement as HTMLElement).textContent;
    expect(text).toContain('selling is not approved');
    expect(text).toContain('Emails about orders don’t go out yet');
    expect(text).toContain('Needs a look');
    expect(text).toContain('Test');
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
