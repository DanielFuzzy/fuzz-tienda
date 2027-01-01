import { httpResource } from '@angular/common/http';
import { Typed } from '../../shared/unsaved';
import { Component, inject, input, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { describeError } from '../../core/api/problem';
import { LocalDatePipe, TranslatePipe } from '../../shared/i18n/i18n';
import { OrderSummary } from './order-summary';
import { AdminOrder, DISPUTES, OrdersApi, PAYMENTS, PROBLEMS } from './orders.api';

/** One order, for whoever packs and sends it. */
import { Todo } from '../todo/todo';

@Component({
  selector: 'cv-order-page',
  imports: [Typed, LocalDatePipe, OrderSummary, RouterLink, TranslatePipe],
  template: `
    <p>
      <a routerLink="/orders">← {{ 'Orders' | t }}</a>
    </p>
    @if (found.error(); as problem) {
      <p class="notice error" role="alert">{{ describeError(problem) }}</p>
    } @else if (!found.hasValue()) {
      <p class="muted" role="status">{{ 'Loading…' | t }}</p>
    } @else {
      @let all = found.value();
      @let one = all.order;
      <div class="page-head">
        <h1>{{ 'Order {0}' | t: one.number }}</h1>
      </div>
      <p class="muted">
        {{ one.createdAt | date: 'medium' }} · {{ payments[one.payment] }}
        @if (one.paidAt) {
          {{ one.paidAt | date: 'medium' }}
        }
      </p>
      @if (one.test) {
        <p class="notice">{{ 'This is a test. No money moved.' | t }}</p>
      }
      @if (all.problem; as problem) {
        <p class="notice error" role="alert">{{ problems[problem] }}</p>
      }
      @if (all.dispute; as dispute) {
        <p class="notice" [class.error]="dispute !== 'WON'">{{ disputes[dispute] }}</p>
      }
      @if (one.payment === 'PAID' && one.tax === 0) {
        <p class="notice error" role="alert">
          {{
            'Stripe found no tax in this order. Check in Stripe that the shop is registered for tax where this order goes.'
              | t
          }}
        </p>
      }
      @if (one.status === 'REFUNDED') {
        <p class="notice">
          {{
            'All of it was refunded. The cymbals stay marked as sold: if you keep them, offer them again yourself.'
              | t
          }}
        </p>
      }
      <section class="panel">
        <cv-order-summary [order]="one" />
        <p class="cymbals">
          @for (line of one.lines; track line.cymbalId) {
            <a [routerLink]="['/cymbals', line.cymbalId]">{{ line.name }}</a>
          }
        </p>
        @if (one.payment === 'PAID') {
          <p class="muted">
            {{
              'If a cymbal is also offered somewhere else, such as Facebook, take that listing down.'
                | t
            }}
          </p>
        }
        @if (all.paymentId) {
          <p class="muted">{{ 'Payment in Stripe: {0}' | t: all.paymentId }}</p>
        }
      </section>
      <section class="panel">
        <h2>{{ 'Customer' | t }}</h2>
        @if (all.contact.name) {
          <p>{{ all.contact.name }}</p>
        }
        @if (all.contact.email; as email) {
          <p>
            <a [href]="'mailto:' + email">{{ email }}</a>
          </p>
        }
        @if (all.delivery.phone) {
          <p>{{ all.delivery.phone }}</p>
        }
        <h2>{{ 'Address' | t }}</h2>
        @for (line of all.delivery.address; track $index) {
          <div>{{ line }}</div>
        } @empty {
          <p class="muted">
            {{ 'The payment page did not ask for one. Agree on it with the customer.' | t }}
          </p>
        }
      </section>
      @if (one.shipment; as shipment) {
        <section class="panel">
          <h2>{{ 'Shipped' | t }}</h2>
          <p>
            {{ shipment.shippedAt | date: 'medium' }}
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
        </section>
      } @else if (one.payment === 'PAID' && one.status !== 'REFUNDED') {
        <form
          cvTyped
          class="panel"
          (submit)="$event.preventDefault(); ship(one.id, $any($event.target))"
        >
          <h2>{{ 'Send it' | t }}</h2>
          <div class="field">
            <label for="carrier">{{ 'Carrier' | t }}</label>
            <input id="carrier" name="carrier" maxlength="100" />
          </div>
          <div class="field">
            <label for="tracking">{{ 'Tracking number' | t }}</label>
            <input id="tracking" name="tracking" maxlength="100" />
          </div>
          <div class="field">
            <label for="trackingUrl">{{ 'Address to follow the parcel' | t }}</label>
            <input
              id="trackingUrl"
              name="trackingUrl"
              type="url"
              maxlength="2000"
              placeholder="https://"
            />
          </div>
          <p class="muted">
            {{ 'The customer gets an email with this, once emails are set up.' | t }}
          </p>
          @if (error(); as message) {
            <p class="notice error" role="alert">{{ message }}</p>
          }
          <button class="button primary" [disabled]="busy()">
            {{ 'Mark as shipped' | t }}
          </button>
        </form>
      }
    }
  `,
  styles: `
    :host {
      display: grid;
      gap: 1rem;
      max-width: 44rem;
    }
    p,
    h2 {
      margin: 0;
    }
    h2 {
      font-size: 1.05rem;
    }
    .panel {
      display: grid;
      gap: 0.6rem;
      overflow-wrap: anywhere;
    }
    .cymbals {
      display: grid;
      gap: 0.25rem;
    }
    .button {
      justify-self: start;
    }
  `,
})
export class OrderPage {
  readonly id = input.required<string>();

  private readonly api = inject(OrdersApi);
  private readonly todo = inject(Todo);
  protected readonly describeError = describeError;
  protected readonly payments = PAYMENTS;
  protected readonly problems = PROBLEMS;
  protected readonly disputes = DISPUTES;
  protected readonly found = httpResource<AdminOrder>(() => `/api/orders/${this.id()}`);
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);

  protected async ship(id: string, form: HTMLFormElement): Promise<void> {
    const entered = new FormData(form);
    const text = (name: string) => String(entered.get(name) ?? '').trim();
    this.busy.set(true);
    this.error.set(null);
    try {
      await this.api.ship(id, {
        carrier: text('carrier'),
        tracking: text('tracking'),
        trackingUrl: text('trackingUrl'),
      });
      this.found.reload();
      this.todo.reload();
    } catch (problem) {
      this.error.set(describeError(problem));
    } finally {
      this.busy.set(false);
    }
  }
}
