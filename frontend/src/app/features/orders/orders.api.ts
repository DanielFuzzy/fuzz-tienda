import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { labels } from '../../shared/i18n/i18n';
import { Money } from '../../shared/money';

export type Payment = 'STARTING' | 'OPEN' | 'PROCESSING' | 'PAID' | 'FAILED' | 'EXPIRED';
/** What becomes of the order itself. It follows from the payment and the shipment. */
export type OrderStatus = 'PENDING' | 'CONFIRMED' | 'SHIPPED' | 'REFUNDED' | 'CLOSED';

export type Dispute = 'OPEN' | 'WON' | 'LOST';

export interface OrderLine {
  cymbalId: string;
  name: string;
  price: Money;
  photoId: string | null;
}

export interface Shipment {
  carrier: string | null;
  tracking: string | null;
  trackingUrl: string | null;
  shippedAt: string;
}

export interface Order {
  id: string;
  number: string;
  /** Made with Stripe's test keys, so that no money moved. */
  test: boolean;
  status: OrderStatus;
  payment: Payment;
  createdAt: string;
  paidAt: string | null;
  lines: OrderLine[];
  subtotal: Money;
  /** Null while it is still to be agreed on. */
  shipping: number | null;
  /** How much of the total is tax. Null when none was calculated. */
  tax: number | null;
  /** What was collected online. */
  total: Money;
  /** What went back of it, confirmed by Stripe. Null without any. */
  refunded: number | null;
  address: string[];
  shipment: Shipment | null;
}

export interface AdminOrder {
  order: Order;
  contact: { email: string | null; name: string | null; language: string };
  delivery: { name: string | null; phone: string | null; address: string[] };
  /** What the owner has to look at in Stripe. */
  problem: 'AMOUNT_DIFFERS' | 'CYMBAL_NOT_AVAILABLE' | null;
  /** Whether the customer's bank took the payment back. */
  dispute: Dispute | null;
  paymentId: string | null;
}

export interface AdminOrders {
  mode: 'OFF' | 'TEST' | 'LIVE_NOT_APPROVED' | 'LIVE';
  /** Whether emails about orders go out. */
  emails: boolean;
  orders: AdminOrder[];
}

/**
 * What an admin has to do. A test order only counts while the shop is being tried out: later it
 * would wait forever for a parcel that nobody sends.
 */
export function turnsOf({ mode, orders }: AdminOrders): {
  toShip: AdminOrder[];
  toLookAt: AdminOrder[];
} {
  const open = orders.filter(({ order }) => mode === 'TEST' || !order.test);
  const needsLook = ({ order, problem, dispute }: AdminOrder) =>
    dispute === 'OPEN' || (!!problem && order.status !== 'REFUNDED' && !order.shipment);
  return {
    toLookAt: open.filter(needsLook),
    toShip: open.filter(
      (each) =>
        !needsLook(each) &&
        each.order.payment === 'PAID' &&
        each.order.status !== 'REFUNDED' &&
        !each.order.shipment,
    ),
  };
}

/** Whether this account can pay online, and what a payment page is open for already. */
export interface CheckoutState {
  available: boolean;
  /** With Stripe's test keys, which only admins can use. */
  test: boolean;
  asksForAddress: boolean;
  /** Whether Stripe works out the tax that the prices include. */
  taxIncluded: boolean;
  openCymbals: string[];
  /** Where this person pays something else than the shop shows, as after an offer. */
  ownPrices: { cymbalId: string; price: Money; agreed: boolean }[];
}

export const PAYMENTS = labels<Payment>({
  STARTING: 'Waiting for the payment',
  OPEN: 'Waiting for the payment',
  PROCESSING: 'Payment on its way',
  PAID: 'Paid',
  FAILED: 'Not paid',
  EXPIRED: 'Not paid',
});

export const DISPUTES = labels<Dispute>({
  OPEN: 'The customer’s bank disputes this payment. Answer in Stripe before the deadline shown there.',
  WON: 'The bank disputed this payment, and the money stays with you.',
  LOST: 'The bank gave this payment back to the customer.',
});

export const PROBLEMS = labels({
  AMOUNT_DIFFERS:
    'Stripe collected another amount than this order asked for. Look at the payment in Stripe. The cymbals stay reserved.',
  CYMBAL_NOT_AVAILABLE:
    'It was paid when a cymbal was no longer available. Refund it in Stripe and tell the customer.',
});

@Injectable({ providedIn: 'root' })
export class OrdersApi {
  private readonly http = inject(HttpClient);

  /** @return the address of Stripe's payment page */
  async startCheckout(): Promise<string> {
    const started = await firstValueFrom(this.http.post<{ url: string }>('/api/me/checkout', null));
    return started.url;
  }

  cancelCheckout(): Promise<unknown> {
    return firstValueFrom(this.http.delete('/api/me/checkout'));
  }

  ship(
    id: string,
    shipment: { carrier: string; tracking: string; trackingUrl: string },
  ): Promise<unknown> {
    return firstValueFrom(this.http.post(`/api/orders/${id}/shipment`, shipment));
  }
}
