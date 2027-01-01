import { httpResource } from '@angular/common/http';
import { Component } from '@angular/core';
import { RouterLink } from '@angular/router';
import { describeError } from '../../core/api/problem';
import { LocalDatePipe, TranslatePipe } from '../../shared/i18n/i18n';
import { formatMoney } from '../../shared/money';
import { AdminOrders, PAYMENTS } from './orders.api';

/** Every purchase in the shop, and whether customers can pay at all. */
@Component({
  selector: 'cv-orders-page',
  imports: [LocalDatePipe, RouterLink, TranslatePipe],
  template: `
    <div class="page-head">
      <h1>{{ 'Orders' | t }}</h1>
    </div>
    @if (found.error(); as problem) {
      <p class="notice error" role="alert">{{ describeError(problem) }}</p>
    } @else if (!found.hasValue()) {
      <p class="muted" role="status">{{ 'Loading…' | t }}</p>
    } @else {
      @let all = found.value();
      @switch (all.mode) {
        @case ('OFF') {
          <p class="notice">
            {{ 'Paying online is off. The guide for the host says how to set up Stripe.' | t }}
          </p>
        }
        @case ('TEST') {
          <p class="notice">
            {{
              'Stripe is in test mode. Only admins can check out, and no money moves. The cymbals of a test order are still marked as sold.'
                | t
            }}
          </p>
        }
        @case ('LIVE_NOT_APPROVED') {
          <p class="notice">
            {{
              'There are live keys of Stripe, but selling is not approved in the settings yet, so nobody can pay.'
                | t
            }}
          </p>
        }
      }
      @if (all.mode !== 'OFF' && !all.emails) {
        <p class="notice">
          {{ 'Emails about orders don’t go out yet, so look here for new orders.' | t }}
        </p>
      }
      <ul>
        @for (each of all.orders; track each.order.id) {
          @let one = each.order;
          <li>
            <a class="panel" [routerLink]="['/orders', one.id]">
              <strong>
                {{ one.number }}
                @if (one.test) {
                  <span class="muted">· {{ 'Test' | t }}</span>
                }
              </strong>
              <span>{{ formatMoney(one.total) }}</span>
              <span class="muted">
                {{ one.createdAt | date: 'medium' }}
                @if (each.contact.name ?? each.contact.email; as who) {
                  · {{ who }}
                }
              </span>
              <span>
                @if (each.problem || each.dispute === 'OPEN') {
                  <strong class="problem">{{ 'Needs a look' | t }}</strong>
                } @else {
                  {{
                    one.status === 'REFUNDED'
                      ? ('Refunded' | t)
                      : one.shipment
                        ? ('Shipped' | t)
                        : payments[one.payment]
                  }}
                }
              </span>
            </a>
          </li>
        } @empty {
          <li class="muted">{{ 'No orders yet.' | t }}</li>
        }
      </ul>
    }
  `,
  styles: `
    ul {
      display: grid;
      gap: 0.75rem;
      margin: 1rem 0 0;
      padding: 0;
      list-style: none;
    }
    a.panel {
      display: grid;
      grid-template-columns: 1fr auto;
      gap: 0.35rem 1rem;
      color: inherit;
      text-decoration: none;
      overflow-wrap: anywhere;
    }
    .problem {
      color: var(--danger);
    }
  `,
})
export class OrdersPage {
  protected readonly found = httpResource<AdminOrders>(() => '/api/orders');
  protected readonly payments = PAYMENTS;
  protected readonly formatMoney = formatMoney;
  protected readonly describeError = describeError;
}
