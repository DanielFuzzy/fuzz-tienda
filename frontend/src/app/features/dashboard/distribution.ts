import { Component, computed, input } from '@angular/core';
import { TranslatePipe, t } from '../../shared/i18n/i18n';

const MAX_ROWS = 8;

/**
 * Counts or amounts per category as horizontal bars. It is a real table, so every value is readable without
 * the bars; one series needs one hue and no legend.
 */
@Component({
  selector: 'cv-distribution',
  imports: [TranslatePipe],
  template: `
    <table class="panel">
      <caption>
        {{
          heading()
        }}
      </caption>
      <thead class="visually-hidden">
        <tr>
          <th scope="col">{{ 'Name' | t }}</th>
          <th scope="col">{{ unit() ?? ('Cymbals' | t) }}</th>
        </tr>
      </thead>
      <tbody>
        @for (row of bars(); track row.label) {
          <tr>
            <th scope="row">{{ row.label }}</th>
            <td>
              <span class="bar" [style.width.%]="row.share"></span>
              <span class="value">{{ format()(row.count) }}</span>
            </td>
          </tr>
        }
      </tbody>
    </table>
  `,
  styles: `
    table {
      display: block;
    }
    caption {
      display: block;
      margin-bottom: 0.75rem;
      font-size: 1.25rem;
      font-weight: 700;
      font-stretch: 112%;
      text-align: left;
    }
    /* One grid for all rows, so that every bar is measured against the same width. */
    tbody {
      display: grid;
      grid-template-columns: fit-content(8rem) minmax(0, 1fr) auto;
      gap: 0.5rem 0.75rem;
    }
    tr,
    td {
      display: grid;
      grid-column: 1 / -1;
      grid-template-columns: subgrid;
      align-items: center;
    }
    td {
      grid-column: 2 / -1;
      padding: 0;
      font-variant-numeric: tabular-nums;
    }
    th {
      padding: 0;
      font-weight: 400;
      text-align: left;
      overflow-wrap: anywhere;
    }
    .value {
      text-align: right;
      white-space: nowrap;
    }
    .bar {
      height: 0.75rem;
      min-width: 3px;
      border-radius: 0 4px 4px 0;
      background: var(--bronze);
    }
  `,
})
export class Distribution {
  readonly heading = input.required<string>();
  /** What the numbers mean, for screen readers. */
  readonly unit = input<string>();
  readonly format = input<(value: number) => string>(String);
  /** Names the last row when there are too many. */
  readonly restLabel = input<string>();
  /** In the order to show, usually from largest to smallest. */
  readonly rows = input.required<{ label: string; count: number }[]>();

  protected readonly bars = computed(() => {
    const all = this.rows();
    const shown =
      all.length <= MAX_ROWS
        ? all
        : [
            ...all.slice(0, MAX_ROWS - 1),
            {
              label: this.restLabel() ?? t('All others'),
              count: all.slice(MAX_ROWS - 1).reduce((sum, row) => sum + row.count, 0),
            },
          ];
    const largest = Math.max(...shown.map((row) => row.count));
    return shown.map((row) => ({ ...row, share: (row.count / largest) * 100 }));
  });
}
