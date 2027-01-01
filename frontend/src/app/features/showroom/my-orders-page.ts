import { httpResource } from '@angular/common/http';
import { Component } from '@angular/core';
import { RouterLink } from '@angular/router';
import { describeError } from '../../core/api/problem';
import { LocalDatePipe, TranslatePipe } from '../../shared/i18n/i18n';
import { formatMoney } from '../../shared/money';
import { Order, PAYMENTS } from '../orders/orders.api';

/** What the person who is signed in has bought. */
@Component({
  selector: 'cv-my-orders-page',
  imports: [LocalDatePipe, RouterLink, TranslatePipe],
  template: `
    <p>
      <a routerLink="/catalogo/platillos">← {{ 'Back to the collection' | t }}</a>
    </p>
    <div class="page-head">
      <h1>{{ 'My orders' | t }}</h1>
    </div>
    @if (orders.error(); as problem) {
      <p class="notice error" role="alert">{{ describeError(problem) }}</p>
    } @else if (!orders.hasValue()) {
      <p class="muted" role="status">{{ 'Loading…' | t }}</p>
    } @else {
      <ul>
        @for (one of orders.value(); track one.id) {
          <li>
            <a class="panel" [routerLink]="['/catalogo/pedidos', one.id]">
              <strong>{{ one.number }}</strong>
              <span>{{ formatMoney(one.total) }}</span>
              <span class="muted">{{ one.createdAt | date: 'longDate' }}</span>
              <span>{{
                one.status === 'REFUNDED'
                  ? ('Refunded' | t)
                  : one.shipment
                    ? ('Shipped' | t)
                    : payments[one.payment]
              }}</span>
            </a>
          </li>
        } @empty {
          <li class="notice">{{ 'You have not ordered anything yet.' | t }}</li>
        }
      </ul>
    }
  `,
  styles: `
    ul {
      display: grid;
      gap: 0.75rem;
      max-width: 40rem;
      margin: 0;
      padding: 0;
      list-style: none;
    }
    a.panel {
      display: grid;
      grid-template-columns: 1fr auto;
      gap: 0.35rem 1rem;
      color: inherit;
      text-decoration: none;
    }
  `,
})
export class MyOrdersPage {
  protected readonly orders = httpResource<Order[]>(() => '/api/me/orders');
  protected readonly payments = PAYMENTS;
  protected readonly formatMoney = formatMoney;
  protected readonly describeError = describeError;
}
