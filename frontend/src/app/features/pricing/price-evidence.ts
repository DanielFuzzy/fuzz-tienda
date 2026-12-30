import { Component, input } from '@angular/core';
import { LocalDatePipe, TranslatePipe } from '../../shared/i18n/i18n';
import { formatMoney } from '../../shared/money';
import { GRADES } from '../collection/collection.api';
import { EVIDENCE_SOURCES, PRICE_KINDS, PriceEvidenceItem, USES } from './pricing.api';

/** The prices behind a suggestion, and why each of them counts or not. */
@Component({
  selector: 'cv-price-evidence',
  imports: [LocalDatePipe, TranslatePipe],
  template: `
    <ul>
      @for (item of evidence(); track $index) {
        <li [class.muted]="item.use !== 'COUNTED' && item.use !== 'PART_OF_NEW'">
          {{ money(item.price) }} · {{ kinds[item.kind] }} ·
          @if (item.url) {
            <a [href]="item.url" target="_blank" rel="noopener noreferrer">{{ item.title }}</a>
          } @else {
            {{ item.title }}
          }
          @if (item.use === 'PART_OF_NEW' && usedPercent(); as percent) {
            <div>
              {{
                'New one: {0}. A used one is worth {1}% of that.' | t: money(item.price) : percent
              }}
            </div>
          }
          @if (item.offered) {
            <div class="muted">{{ 'Offered as: {0}' | t: item.offered }}</div>
          }
          <div class="muted">
            {{ sources[item.source] }}
            @if (item.place) {
              , {{ item.place }}
            }
            , {{ item.day | date: 'mediumDate' }},
            {{ item.grade ? grades[item.grade] : ('condition unknown' | t) }}.
            {{ uses[item.use] }}
          </div>
        </li>
      }
    </ul>
  `,
  styles: `
    ul {
      margin: 0;
      padding: 0;
      list-style: none;
    }
    li {
      padding: 0.3rem 0;
      overflow-wrap: anywhere;
    }
  `,
})
export class PriceEvidence {
  readonly evidence = input.required<PriceEvidenceItem[]>();
  readonly currency = input.required<string>();
  readonly usedPercent = input<number | null>();

  protected readonly kinds = PRICE_KINDS;
  protected readonly sources = EVIDENCE_SOURCES;
  protected readonly grades = GRADES;
  protected readonly uses = USES;

  protected money(amount: number): string {
    return formatMoney({ amount, currency: this.currency() });
  }
}
