import { Component, input } from '@angular/core';
import { TranslatePipe, locale } from '../../shared/i18n/i18n';
import { formatMoney } from '../../shared/money';
import { Profit } from './pricing.api';

/** What one price leaves. Says when something is missing in the figures. */
@Component({
  selector: 'cv-profit-figures',
  imports: [TranslatePipe],
  template: `
    @let shown = profit();
    <dl>
      <div>
        <dt>{{ 'Gross profit' | t }}</dt>
        <dd [class.loss]="shown.gross < 0">{{ money(shown.gross) }}</dd>
      </div>
      <div>
        <dt>{{ 'Margin (part of the price)' | t }}</dt>
        <dd>{{ percent(shown.marginPercent) }}</dd>
      </div>
      @if (shown.markupPercent !== null) {
        <div>
          <dt>{{ 'Markup (added to the cost)' | t }}</dt>
          <dd>{{ percent(shown.markupPercent) }}</dd>
        </div>
      }
      @if (shown.net !== null) {
        <div>
          <dt>{{ 'Costs of selling' | t }}</dt>
          <dd>{{ money(shown.sellingCosts!) }}</dd>
        </div>
        <div class="net">
          <dt>{{ 'Net profit' | t }}</dt>
          <dd [class.loss]="shown.net < 0">
            {{ money(shown.net) }} ({{ percent(shown.netMarginPercent!) }})
          </dd>
        </div>
      }
    </dl>
    @if (!shown.sellingCostsComplete) {
      <p class="muted">
        {{
          (shown.net === null
            ? 'The costs of selling are unknown, so less will be left.'
            : 'Some costs of selling are unknown, so less may be left.'
          ) | t
        }}
      </p>
    }
    @if (!costComplete()) {
      <p class="muted">
        {{ 'Shipping or taxes of the purchase are unknown, so the profit may be lower.' | t }}
      </p>
    }
  `,
  styles: `
    dl {
      margin: 0;
    }
    dl div {
      display: flex;
      justify-content: space-between;
      gap: 1rem;
      padding: 0.2rem 0;
    }
    dt {
      font-weight: 400;
    }
    dd {
      margin: 0;
      font-variant-numeric: tabular-nums;
      text-align: right;
    }
    .net {
      border-top: 1px solid var(--line);
      font-weight: 600;
    }
    .net dt {
      font-weight: 600;
    }
    .loss {
      color: var(--danger);
    }
    p {
      margin: 0.35rem 0 0;
      font-size: 0.9375rem;
    }
  `,
})
export class ProfitFigures {
  readonly profit = input.required<Profit>();
  readonly costComplete = input(true);

  protected money(amount: number): string {
    return formatMoney({ amount, currency: this.profit().price.currency });
  }

  protected percent(value: number): string {
    return new Intl.NumberFormat(locale(), {
      style: 'percent',
      maximumFractionDigits: 1,
    }).format(value / 100);
  }
}
