import { Component, computed, input } from '@angular/core';

const MAX_ROWS = 8;

/**
 * Counts per category as horizontal bars. It is a real table, so every value is readable without
 * the bars; one series needs one hue and no legend.
 */
@Component({
  selector: 'cv-distribution',
  template: `
    <table class="panel">
      <caption>
        {{
          heading()
        }}
      </caption>
      <thead class="visually-hidden">
        <tr>
          <th scope="col">Name</th>
          <th scope="col">Cymbals</th>
        </tr>
      </thead>
      <tbody>
        @for (row of bars(); track row.label) {
          <tr>
            <th scope="row">{{ row.label }}</th>
            <td>
              <span class="bar" [style.width.%]="row.share"></span>
              <span>{{ row.count }}</span>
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
    tbody {
      display: grid;
      gap: 0.5rem;
    }
    tr {
      display: grid;
      grid-template-columns: 8rem minmax(0, 1fr);
      align-items: center;
      gap: 0.75rem;
    }
    th {
      font-weight: 400;
      text-align: left;
      overflow-wrap: anywhere;
    }
    td {
      display: flex;
      align-items: center;
      gap: 0.5rem;
      padding: 0 2rem 0 0;
      font-variant-numeric: tabular-nums;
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
  /** Sorted from largest to smallest. */
  readonly rows = input.required<{ label: string; count: number }[]>();

  protected readonly bars = computed(() => {
    const all = this.rows();
    const shown =
      all.length <= MAX_ROWS
        ? all
        : [
            ...all.slice(0, MAX_ROWS - 1),
            {
              label: 'All others',
              count: all.slice(MAX_ROWS - 1).reduce((sum, row) => sum + row.count, 0),
            },
          ];
    const largest = Math.max(...shown.map((row) => row.count));
    return shown.map((row) => ({ ...row, share: (row.count / largest) * 100 }));
  });
}
