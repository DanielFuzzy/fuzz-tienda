import { Component, computed, input, output } from '@angular/core';
import { TranslatePipe, text } from '../../shared/i18n/i18n';
import { ORDERS, Order } from './wishes';

/** One button for each way to sort. Pressing it again turns the direction, where there are two. */
const WAYS: { label: ReturnType<typeof text>; orders: [Order, Order?] }[] = [
  { label: text('Mixed'), orders: ['MIXED'] },
  { label: text('Size'), orders: ['SMALLEST', 'LARGEST'] },
  { label: text('Price'), orders: ['CHEAPEST', 'DEAREST'] },
  { label: text('Brand'), orders: ['NAME'] },
  { label: text('Type'), orders: ['TYPE'] },
  { label: text('sort|Available'), orders: ['AVAILABLE'] },
  { label: text('sort|New'), orders: ['NEWEST'] },
];

/** Sorts the display case, and the grid just the same. */
@Component({
  selector: 'cv-order-buttons',
  imports: [TranslatePipe],
  template: `
    <div role="group" [class.whole]="whole()" [attr.aria-label]="'Sort by' | t">
      <span aria-hidden="true">{{ 'Sort by' | t }}</span>
      @for (way of ways(); track way.label) {
        <button type="button" [attr.aria-pressed]="way.pressed" (click)="chosen.emit(way.next)">
          {{ way.label | t }}
          @if (way.arrow) {
            <span class="visually-hidden">({{ way.description }})</span>
            <span aria-hidden="true">{{ way.arrow }}</span>
          }
        </button>
      }
    </div>
  `,
  styles: `
    div {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 0.4rem;
    }
    div > span {
      margin-right: 0.25rem;
      font-weight: 600;
    }
    button {
      flex: none;
      min-height: 2.75rem;
      padding: 0 0.95rem;
      border: 1px solid var(--field-line);
      border-radius: 99px;
      background: var(--surface);
      font-weight: 650;
    }
    button:hover {
      border-color: var(--ink);
    }
    button[aria-pressed='true'] {
      border-color: var(--bronze-bright);
      background: var(--bronze-wash);
      color: var(--bronze-bright);
    }
    /* One line on a phone, to be pushed sideways. */
    @media (max-width: 52rem) {
      div:not(.whole) {
        flex-wrap: nowrap;
        margin: 0 -1rem;
        padding: 3px 1rem;
        overflow-x: auto;
        scrollbar-width: none;
      }
      div:not(.whole) > span {
        display: none;
      }
    }
  `,
})
export class OrderButtons {
  readonly order = input.required<Order>();
  /** On several lines also on a phone. */
  readonly whole = input(false);
  readonly chosen = output<Order>();

  protected readonly ways = computed(() =>
    WAYS.map(({ label, orders: [first, second] }) => {
      const order = this.order();
      const pressed = order === first || order === second;
      return {
        label,
        pressed,
        description: ORDERS[pressed ? order : first],
        arrow: pressed && second ? (order === first ? '↑' : '↓') : '',
        next: pressed && second && order === first ? second : first,
      };
    }),
  );
}
