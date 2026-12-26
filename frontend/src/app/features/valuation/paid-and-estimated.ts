import { Component, computed, input } from '@angular/core';
import { formatMoney } from '../../shared/money';
import { TranslatePipe } from '../../shared/i18n/i18n';

const MAX_ROWS = 10;

export interface PaidAndEstimated {
  id: string;
  name: string;
  paid: number;
  estimated: number;
}

/** Two bars per cymbal on one scale. A real table, so it reads well without the bars. */
@Component({
  selector: 'cv-paid-and-estimated',
  imports: [TranslatePipe],
  template: `
    <table class="panel">
      <caption>
        {{
          'Paid and estimated' | t
        }}
        @if (rows().length > shown().length) {
          <small class="muted">{{
            'The {0} with the highest estimates' | t: shown().length
          }}</small>
        }
      </caption>
      <thead>
        <tr>
          <th scope="col">
            <span class="visually-hidden">{{ 'Cymbal' | t }}</span>
          </th>
          <th scope="col"><span class="key paid"></span>{{ 'Paid' | t }}</th>
          <th scope="col"><span class="key"></span>{{ 'Estimated' | t }}</th>
        </tr>
      </thead>
      <tbody>
        @for (row of shown(); track row.id) {
          <tr>
            <th scope="row">{{ row.name }}</th>
            <td>
              <span class="track"
                ><span class="bar paid" [style.width.%]="share(row.paid)"></span
              ></span>
              <span class="value">{{ label(row.paid) }}</span>
            </td>
            <td>
              <span class="track"
                ><span class="bar" [style.width.%]="share(row.estimated)"></span
              ></span>
              <span class="value">{{ label(row.estimated) }}</span>
            </td>
          </tr>
        }
      </tbody>
    </table>
  `,
  styles: `
    table,
    caption {
      display: block;
    }
    caption {
      font-size: 1.25rem;
      font-weight: 700;
      font-stretch: 112%;
      text-align: left;
    }
    small {
      display: block;
      font-size: 0.9375rem;
      font-weight: 400;
      font-stretch: 100%;
    }
    thead tr {
      display: flex;
      gap: 1.25rem;
      margin: 0.5rem 0 0.75rem;
    }
    th {
      padding: 0;
      font-weight: 400;
      text-align: left;
    }
    thead th:first-child {
      position: absolute;
    }
    .key {
      display: inline-block;
      width: 0.75rem;
      height: 0.75rem;
      margin-right: 0.4rem;
      border-radius: 2px;
      background: var(--bronze);
    }
    .paid {
      background: var(--paid);
    }
    :host {
      --paid: #3f9fd0;
    }
    /* One grid, so that every bar is measured against the same width. */
    tbody {
      display: grid;
      grid-template-columns: minmax(0, 1fr) auto;
      gap: 2px 0.75rem;
    }
    tbody tr,
    td {
      display: grid;
      grid-column: 1 / -1;
      grid-template-columns: subgrid;
      align-items: center;
    }
    tbody tr {
      row-gap: 2px;
      padding-bottom: 0.7rem;
    }
    tbody th {
      grid-column: 1 / -1;
      overflow-wrap: anywhere;
    }
    td {
      padding: 0;
      line-height: 1.25;
      font-variant-numeric: tabular-nums;
    }
    .bar {
      display: block;
      height: 0.75rem;
      min-width: 3px;
      border-radius: 0 4px 4px 0;
      background: var(--bronze);
    }
    .bar.paid {
      background: var(--paid);
    }
    .value {
      text-align: right;
      white-space: nowrap;
    }
  `,
})
export class PaidAndEstimatedChart {
  readonly rows = input.required<PaidAndEstimated[]>();
  readonly currency = input.required<string>();

  protected readonly shown = computed(() =>
    [...this.rows()].sort((one, other) => other.estimated - one.estimated).slice(0, MAX_ROWS),
  );
  private readonly largest = computed(
    () => Math.max(...this.shown().flatMap((row) => [row.paid, row.estimated])) || 1,
  );

  protected share(amount: number): number {
    return (amount / this.largest()) * 100;
  }

  protected label(amount: number): string {
    return formatMoney({ amount, currency: this.currency() });
  }
}
