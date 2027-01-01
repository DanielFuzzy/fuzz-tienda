import { httpResource } from '@angular/common/http';
import { Typed } from '../../shared/unsaved';
import { Component, effect, inject, input, signal } from '@angular/core';
import { describeError } from '../../core/api/problem';
import { LocalDatePipe, TranslatePipe } from '../../shared/i18n/i18n';
import { formatMoney } from '../../shared/money';
import { GRADES, Grade, options } from '../collection/collection.api';
import { PriceEvidence } from './price-evidence';
import {
  CONFIDENCES,
  DECISIONS,
  DecisionKind,
  EVIDENCE_SOURCES,
  MARKETS,
  Market,
  MarketSuggestions,
  PRICE_KINDS,
  PriceKind,
  PricingApi,
  REASONS,
} from './pricing.api';

/** Suggests what to ask, with the evidence. The owner accepts, changes or rejects it. */
@Component({
  selector: 'cv-cymbal-price',
  imports: [Typed, LocalDatePipe, PriceEvidence, TranslatePipe],
  templateUrl: './cymbal-price.html',
  styleUrl: './cymbal-price.scss',
})
export class CymbalPrice {
  private readonly api = inject(PricingApi);

  readonly cymbalId = input.required<string>();
  readonly readOnly = input(false);
  readonly registeredAt = input<string>();

  protected readonly describeError = describeError;
  protected readonly markets = MARKETS;
  protected readonly confidences = CONFIDENCES;
  protected readonly reasons = REASONS;
  protected readonly sources = EVIDENCE_SOURCES;
  protected readonly decisions = DECISIONS;
  protected readonly kindNames = PRICE_KINDS;
  protected readonly kinds = options(PRICE_KINDS);
  protected readonly grades = options(GRADES);
  protected readonly today = new Date().toLocaleDateString('sv');
  protected readonly found = httpResource<MarketSuggestions[]>(
    () => `/api/cymbals/${this.cymbalId()}/price-suggestions`,
  );
  /** The market a price is being entered for. */
  protected readonly entering = signal<Market | null>(null);
  /** The suggestion whose price is being changed. */
  protected readonly changing = signal<string | null>(null);
  protected readonly removing = signal<string | null>(null);
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);

  private looks = 0;
  private waits = 0;

  constructor() {
    // The first price of a new cymbal is worked out a moment after it was registered.
    effect((onCleanup) => {
      const isNew = Date.now() - Date.parse(this.registeredAt() ?? '') < 60_000;
      const none = this.found.hasValue() && this.found.value().every((e) => !e.suggestions.length);
      if (isNew && none && !this.found.isLoading() && this.looks < 6) {
        const timer = setTimeout(() => {
          this.looks++;
          this.found.reload();
        }, 1500);
        onCleanup(() => clearTimeout(timer));
      }
    });
    // A search of the market takes up to some minutes.
    effect((onCleanup) => {
      const searching =
        this.found.hasValue() && this.found.value().some((each) => each.research?.searching);
      if (searching && !this.found.isLoading() && this.waits < 100) {
        const timer = setTimeout(() => {
          this.waits++;
          this.found.reload();
        }, 4000);
        onCleanup(() => clearTimeout(timer));
      }
    });
  }

  protected money(amount: number, currency: string): string {
    return formatMoney({ amount, currency });
  }

  protected suggest(market: Market): Promise<void> {
    return this.run(() => this.api.suggest(this.cymbalId(), market));
  }

  protected searchMarket(): Promise<void> {
    this.waits = 0;
    return this.run(() => this.api.searchMarket(this.cymbalId()));
  }

  protected decide(id: string, kind: DecisionKind, price?: string): Promise<void> {
    return this.run(async () => {
      await this.api.decide(id, kind, price ? Number(price) : null);
      this.changing.set(null);
    });
  }

  protected enter(
    market: Market,
    kind: string,
    title: string,
    price: string,
    grade: string,
    seenOn: string,
    url: string,
  ): Promise<void> {
    return this.run(async () => {
      await this.api.enterPrice(this.cymbalId(), {
        market,
        kind: kind as PriceKind,
        title: title.trim(),
        url: url.trim() || null,
        price: Number(price),
        grade: (grade || null) as Grade | null,
        seenOn,
      });
      this.entering.set(null);
    });
  }

  protected remove(id: string): Promise<void> {
    return this.run(async () => {
      await this.api.removePrice(id);
      this.removing.set(null);
    });
  }

  /** An action only closes its own form. Another one may have been opened in the meantime. */
  private async run(action: () => Promise<unknown>): Promise<void> {
    if (this.busy()) {
      return;
    }
    this.busy.set(true);
    this.error.set(null);
    try {
      await action();
      this.found.reload();
    } catch (error) {
      this.error.set(describeError(error));
    } finally {
      this.busy.set(false);
    }
  }
}
