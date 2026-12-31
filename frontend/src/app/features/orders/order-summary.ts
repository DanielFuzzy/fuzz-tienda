import { Component, input } from '@angular/core';
import { TranslatePipe } from '../../shared/i18n/i18n';
import { formatMoney } from '../../shared/money';
import { Order } from './orders.api';

/** What was bought and what it cost, for the customer and for admins alike. */
@Component({
  selector: 'cv-order-summary',
  imports: [TranslatePipe],
  template: `
    @let one = order();
    <ul>
      @for (line of one.lines; track line.cymbalId) {
        <li>
          <span>{{ line.name }}</span>
          <span class="amount">{{ formatMoney(line.price) }}</span>
        </li>
      }
    </ul>
    <dl>
      <dt>{{ 'Shipping' | t }}</dt>
      <dd>
        {{
          one.shipping === null
            ? ('Not included, to be agreed' | t)
            : formatMoney({ amount: one.shipping, currency: one.total.currency })
        }}
      </dd>
      <dt class="total">{{ (one.payment === 'PAID' ? 'Paid online' : 'To pay online') | t }}</dt>
      <dd class="total">{{ formatMoney(one.total) }}</dd>
      @if (one.tax) {
        <dt>{{ 'IVA included' | t }}</dt>
        <dd>{{ formatMoney({ amount: one.tax, currency: one.total.currency }) }}</dd>
      }
      @if (one.refunded !== null) {
        <dt>{{ 'Refunded' | t }}</dt>
        <dd>{{ formatMoney({ amount: one.refunded, currency: one.total.currency }) }}</dd>
      }
    </dl>
  `,
  styles: `
    ul {
      display: grid;
      gap: 0.5rem;
      margin: 0 0 0.75rem;
      padding: 0 0 0.75rem;
      list-style: none;
      border-bottom: 1px solid var(--line);
    }
    li {
      display: flex;
      justify-content: space-between;
      gap: 1rem;
      overflow-wrap: anywhere;
    }
    .amount {
      white-space: nowrap;
    }
    dl {
      display: grid;
      grid-template-columns: 1fr auto;
      gap: 0.4rem 1rem;
      margin: 0;
    }
    dd {
      margin: 0;
      text-align: end;
    }
    .total {
      font-size: 1.1rem;
      font-weight: 650;
    }
  `,
})
export class OrderSummary {
  readonly order = input.required<Order>();
  protected readonly formatMoney = formatMoney;
}
