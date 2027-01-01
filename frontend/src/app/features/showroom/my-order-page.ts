import { httpResource } from '@angular/common/http';
import { Component, computed, effect, inject, input, linkedSignal, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { describeError } from '../../core/api/problem';
import { LocalDatePipe, TranslatePipe } from '../../shared/i18n/i18n';
import { OrderSummary } from '../orders/order-summary';
import { Order } from '../orders/orders.api';
import { FacturaNote } from './factura-note';
import { ShopLists } from './shop-lists';

const ASK_AGAIN_MS = 3000;
/** After two minutes Stripe has usually told, or the customer never paid. */
const MOST_TIMES = 40;

/**
 * One order of the person who is signed in. Stripe sends them here after paying, usually a moment
 * before it tells the shop, so the page asks again until it knows. Coming here proves nothing.
 */
@Component({
  selector: 'cv-my-order-page',
  imports: [FacturaNote, LocalDatePipe, OrderSummary, RouterLink, TranslatePipe],
  template: `
    <p>
      <a routerLink="/catalogo/pedidos">← {{ 'My orders' | t }}</a>
    </p>
    @if (order(); as one) {
      <div class="page-head">
        <h1>{{ 'Order {0}' | t: one.number }}</h1>
      </div>
      <p class="muted">{{ one.createdAt | date: 'longDate' }}</p>
      @if (one.test) {
        <p class="notice">{{ 'This is a test. No money moved.' | t }}</p>
      }
      <div class="notice" role="status">
        @switch (one.payment) {
          @case ('PAID') {
            @if (one.status === 'REFUNDED') {
              <h2>{{ 'Your order was refunded' | t }}</h2>
              <p>{{ 'Your bank may take a few days to show the money.' | t }}</p>
            } @else if (one.shipment; as shipment) {
              <h2>{{ 'Your order is on its way' | t }}</h2>
              <p>
                {{ shipment.shippedAt | date: 'longDate' }}
                @if (shipment.carrier) {
                  · {{ shipment.carrier }}
                }
                @if (shipment.tracking) {
                  · {{ shipment.tracking }}
                }
              </p>
              @if (shipment.trackingUrl; as address) {
                <a [href]="address" target="_blank" rel="noopener noreferrer">{{
                  'Follow the parcel' | t
                }}</a>
              }
            } @else {
              <h2>{{ 'Thank you! Your order is paid' | t }}</h2>
              <p>{{ 'We will write to you to agree on the shipping.' | t }}</p>
            }
          }
          @case ('PROCESSING') {
            <h2>{{ 'We are waiting for your payment' | t }}</h2>
            <p>
              {{
                'Your cymbals are reserved. As soon as the payment arrives, your order is confirmed.'
                  | t
              }}
            </p>
          }
          @case ('FAILED') {
            <h2>{{ 'This order was not paid' | t }}</h2>
            <p>{{ 'Nothing was sold. What was in your cart is still there.' | t }}</p>
            <a class="button" routerLink="/catalogo/carrito">{{ 'My cart' | t }}</a>
          }
          @case ('EXPIRED') {
            <h2>{{ 'This order was not paid' | t }}</h2>
            <p>{{ 'Nothing was sold. What was in your cart is still there.' | t }}</p>
            <a class="button" routerLink="/catalogo/carrito">{{ 'My cart' | t }}</a>
          }
          @default {
            <h2>{{ 'We are confirming your payment' | t }}</h2>
            <p>
              {{
                'This usually takes a few seconds. If you have not paid yet, go on from your cart.'
                  | t
              }}
            </p>
            <a class="button" routerLink="/catalogo/carrito">{{ 'My cart' | t }}</a>
          }
        }
      </div>
      <section class="panel">
        <cv-order-summary [order]="one" />
      </section>
      @if (one.payment === 'PAID' && one.status !== 'REFUNDED') {
        <cv-factura-note [order]="one.number" />
      }
      @if (one.address.length) {
        <section class="panel">
          <h2>{{ 'Address' | t }}</h2>
          @for (line of one.address; track $index) {
            <div>{{ line }}</div>
          }
        </section>
      }
    } @else if (found.error()) {
      <p class="notice error" role="alert">{{ describeError(found.error()) }}</p>
    } @else {
      <p class="muted" role="status">{{ 'Loading…' | t }}</p>
    }
  `,
  styles: `
    :host {
      display: grid;
      gap: 1rem;
      max-width: 40rem;
    }
    p,
    h2 {
      margin: 0;
    }
    h2 {
      font-size: 1.1rem;
    }
    .notice {
      display: grid;
      justify-items: start;
      gap: 0.6rem;
      overflow-wrap: anywhere;
    }
  `,
})
export class MyOrderPage {
  readonly id = input.required<string>();

  private readonly lists = inject(ShopLists);
  protected readonly describeError = describeError;
  protected readonly found = httpResource<Order>(() => `/api/me/orders/${this.id()}`);
  /** Kept while it is asked for again. */
  protected readonly order = linkedSignal<Order | undefined, Order | undefined>({
    source: () => (this.found.hasValue() ? this.found.value() : undefined),
    computation: (now, before) => now ?? before?.value,
  });
  private readonly payment = computed(() => this.order()?.payment);
  private readonly times = signal(0);

  constructor() {
    effect((onCleanup) => {
      const undecided = this.payment() === 'STARTING' || this.payment() === 'OPEN';
      if (!undecided || this.times() >= MOST_TIMES) {
        return;
      }
      const later = setTimeout(() => {
        this.found.reload();
        this.times.update((times) => times + 1);
      }, ASK_AGAIN_MS);
      onCleanup(() => clearTimeout(later));
    });
    effect(() => {
      // What was bought has left the cart.
      if (this.payment() === 'PAID') {
        void this.lists.refresh();
      }
    });
  }
}
