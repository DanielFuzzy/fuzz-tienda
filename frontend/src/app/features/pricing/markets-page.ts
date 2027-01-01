import { httpResource } from '@angular/common/http';
import { Component, inject, linkedSignal, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { describeError } from '../../core/api/problem';
import { protectUnsaved } from '../../shared/unsaved';
import { Phrase, TranslatePipe, text } from '../../shared/i18n/i18n';
import { MARKETS, MARKET_CURRENCIES, MarketRules, PricingApi } from './pricing.api';

type Field = Exclude<keyof MarketRules, 'market'>;

const FIELDS: { key: Field; label: Phrase; percent: boolean }[] = [
  { key: 'feePercent', label: text('Fees, % of the price'), percent: true },
  { key: 'shipping', label: text('Shipping that you pay'), percent: false },
  { key: 'otherCosts', label: text('Other costs of a sale'), percent: false },
  { key: 'minimumProfit', label: text('Smallest net profit'), percent: false },
  { key: 'minimumMarginPercent', label: text('Smallest net margin, %'), percent: true },
  { key: 'usedPercent', label: text('Value of a used one, % of a new one'), percent: true },
];

/** What selling usually costs in each market, and what a sale should leave. */
@Component({
  selector: 'cv-markets-page',
  imports: [RouterLink, TranslatePipe],
  template: `
    <div class="page-head">
      <h1>{{ 'Costs and targets' | t }}</h1>
      <a routerLink="/sales">{{ 'Back to sales' | t }}</a>
    </div>
    <p class="muted intro">
      {{
        'Used to calculate the profit of every cymbal. Leave empty what you don’t know. Enter 0 if there is no such cost.'
          | t
      }}
    </p>
    @if (saved.error(); as problem) {
      <p class="notice error" role="alert">{{ describeError(problem) }}</p>
    } @else if (saved.hasValue()) {
      <form (submit)="$event.preventDefault(); save()">
        @for (each of rules(); track each.market) {
          <section class="panel" [attr.aria-label]="markets[each.market]">
            <h2>{{ markets[each.market] }} ({{ currencies[each.market] }})</h2>
            <div class="fields">
              @for (field of fields; track field.key) {
                <div class="field">
                  <label [for]="each.market + '-' + field.key">{{ field.label | t }}</label>
                  <input
                    #value
                    [id]="each.market + '-' + field.key"
                    type="number"
                    inputmode="decimal"
                    min="0"
                    [attr.max]="field.percent ? 99 : null"
                    step="0.01"
                    [value]="each[field.key] ?? ''"
                    (input)="write(each.market, field.key, value.value)"
                  />
                </div>
              }
            </div>
          </section>
        }
        <p class="muted">
          {{
            'The two targets are what is left after the costs of selling. With both, a price has to reach both.'
              | t
          }}
          {{
            'The value of a used one is only for models without used prices. If it is empty, 70% is used.'
              | t
          }}
        </p>
        @if (error(); as message) {
          <p class="notice error" role="alert">{{ message }}</p>
        }
        <div class="actions">
          <button class="button primary" [disabled]="busy()">{{ 'Save' | t }}</button>
          @if (done()) {
            <span role="status">{{ 'Saved.' | t }}</span>
          }
        </div>
      </form>
    } @else {
      <p class="muted" role="status">{{ 'Loading…' | t }}</p>
    }
  `,
  styles: `
    .intro {
      max-width: 65ch;
      margin-bottom: 1.25rem;
    }
    .panel {
      margin-bottom: 1.25rem;
    }
    h2 {
      margin-bottom: 1rem;
    }
  `,
})
export class MarketsPage {
  private readonly api = inject(PricingApi);

  protected readonly describeError = describeError;
  protected readonly markets = MARKETS;
  protected readonly currencies = MARKET_CURRENCIES;
  protected readonly fields = FIELDS;
  protected readonly saved = httpResource<MarketRules[]>(() => '/api/pricing/markets');
  protected readonly rules = linkedSignal<MarketRules[]>(() =>
    this.saved.hasValue() ? this.saved.value() : [],
  );
  protected readonly busy = signal(false);
  protected readonly done = signal(false);
  protected readonly error = signal<string | null>(null);

  constructor() {
    protectUnsaved(
      () =>
        this.saved.hasValue() &&
        JSON.stringify(this.rules()) !== JSON.stringify(this.saved.value()),
    );
  }

  protected write(market: MarketRules['market'], key: Field, value: string): void {
    this.done.set(false);
    this.rules.update((all) =>
      all.map((each) =>
        each.market === market ? { ...each, [key]: value === '' ? null : +value } : each,
      ),
    );
  }

  protected async save(): Promise<void> {
    this.busy.set(true);
    this.error.set(null);
    this.done.set(false);
    try {
      const rules = this.rules();
      for (const each of rules) {
        await this.api.saveRules(each);
      }
      this.saved.set(rules);
      this.done.set(true);
    } catch (error) {
      this.error.set(describeError(error));
    }
    this.busy.set(false);
  }
}
