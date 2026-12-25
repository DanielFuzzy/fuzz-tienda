import { Component, computed, input } from '@angular/core';
import { formatMoney } from '../../shared/money';
import { Valuation } from './valuation.api';
import { LocalDatePipe, t } from '../../shared/i18n/i18n';

const WIDTH = 480;
const HEIGHT = 150;
const PAD = 8;

interface Point {
  day: string;
  amount: number;
  x: number;
  y: number;
}

/**
 * How the estimates of one cymbal moved. The list beside it has every value, so this is only the
 * overview. It appears once there are two days in one currency to connect.
 */
@Component({
  selector: 'cv-value-history',
  imports: [LocalDatePipe],
  template: `
    @if (points().length > 1) {
      <figure>
        <svg
          [attr.viewBox]="'0 0 ' + width + ' ' + height"
          role="img"
          [attr.aria-label]="description()"
        >
          <line class="base" [attr.x1]="0" [attr.x2]="width" [attr.y1]="base" [attr.y2]="base" />
          <path [attr.d]="path()" />
          @for (point of points(); track point.day) {
            <g>
              <title>{{ point.day | date: 'mediumDate' }}: {{ label(point.amount) }}</title>
              <circle class="hit" [attr.cx]="point.x" [attr.cy]="point.y" r="16" />
              <circle [attr.cx]="point.x" [attr.cy]="point.y" r="5" />
            </g>
          }
        </svg>
        <figcaption class="muted">
          <span>{{ points()[0].day | date: 'mediumDate' }}, {{ label(points()[0].amount) }}</span>
          <span>{{ last().day | date: 'mediumDate' }}, {{ label(last().amount) }}</span>
        </figcaption>
      </figure>
    }
  `,
  styles: `
    figure {
      margin: 0 0 1rem;
    }
    svg {
      display: block;
      width: 100%;
      overflow: visible;
    }
    .base {
      stroke: var(--line);
    }
    path {
      fill: none;
      stroke: var(--bronze);
      stroke-width: 2;
      stroke-linejoin: round;
    }
    circle {
      fill: var(--bronze);
      stroke: var(--surface);
      stroke-width: 2;
    }
    .hit {
      fill: transparent;
      stroke: none;
    }
    figcaption {
      display: flex;
      flex-wrap: wrap;
      justify-content: space-between;
      gap: 0.25rem 1rem;
      margin-top: 0.4rem;
      font-size: 0.9375rem;
    }
  `,
})
export class ValueHistory {
  /** Latest first, as the server sends them. */
  readonly valuations = input.required<Valuation[]>();

  protected readonly width = WIDTH;
  protected readonly height = HEIGHT;
  protected readonly base = HEIGHT - PAD;

  /** The reporting currency if there is one, otherwise only a history in a single currency. */
  private readonly amounts = computed(() => {
    const all = this.valuations();
    const reported = all.filter((each) => each.reporting.amount);
    return reported.length
      ? reported.map((each) => ({ day: each.valuedOn, money: each.reporting.amount! }))
      : all.map((each) => ({ day: each.valuedOn, money: each.amount }));
  });

  protected readonly points = computed<Point[]>(() => {
    const amounts = this.amounts();
    if (new Set(amounts.map((each) => each.money.currency)).size !== 1) {
      return [];
    }
    // The first one of a day is the latest opinion.
    const byDay = new Map<string, number>();
    amounts.forEach(({ day, money }) => byDay.has(day) || byDay.set(day, money.amount));
    const days = [...byDay].reverse();
    const start = Date.parse(days[0][0]);
    const span = Date.parse(days.at(-1)![0]) - start || 1;
    const highest = Math.max(...byDay.values()) || 1;
    return days.map(([day, amount]) => ({
      day,
      amount,
      x: PAD + ((Date.parse(day) - start) / span) * (WIDTH - 2 * PAD),
      y: HEIGHT - PAD - (amount / highest) * (HEIGHT - 2 * PAD),
    }));
  });
  protected readonly last = computed(() => this.points().at(-1)!);
  protected readonly path = computed(
    () =>
      'M' +
      this.points()
        .map(({ x, y }) => `${x.toFixed(1)} ${y.toFixed(1)}`)
        .join('L'),
  );
  protected readonly description = computed(() =>
    t(
      'Estimates over time, from {0} to {1}',
      this.label(this.points()[0].amount),
      this.label(this.last().amount),
    ),
  );

  protected label(amount: number): string {
    return formatMoney({ amount, currency: this.amounts()[0].money.currency });
  }
}
