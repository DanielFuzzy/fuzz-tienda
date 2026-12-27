import { httpResource } from '@angular/common/http';
import { Component, effect, inject, input, signal } from '@angular/core';
import { describeError } from '../../core/api/problem';
import { formatMoney, inBoth } from '../../shared/money';
import { reloadWithCurrency } from '../../shared/reporting-currency';
import {
  CONFIDENCES,
  LISTING_KINDS,
  METHODS,
  Valuation,
  ValuationApi,
  ValuationInput,
} from './valuation.api';
import { ValuationForm } from './valuation-form';
import { ValueHistory } from './value-history';
import { FromServerPipe, LocalDatePipe, TranslatePipe, locale } from '../../shared/i18n/i18n';

const POLL_MILLISECONDS = 2500;

/** What one cymbal is thought to be worth, now and earlier. */
@Component({
  selector: 'cv-cymbal-valuation',
  imports: [FromServerPipe, TranslatePipe, LocalDatePipe, ValuationForm, ValueHistory],
  templateUrl: './cymbal-valuation.html',
  styleUrl: './cymbal-valuation.scss',
})
export class CymbalValuation {
  private readonly api = inject(ValuationApi);

  readonly cymbalId = input.required<string>();
  readonly readOnly = input(false);

  protected readonly describeError = describeError;
  protected readonly money = formatMoney;
  protected readonly inBoth = inBoth;
  protected readonly methods = METHODS;
  protected readonly confidences = CONFIDENCES;
  protected readonly kinds = LISTING_KINDS;
  protected readonly valuations = httpResource<Valuation[]>(
    () => `/api/cymbals/${this.cymbalId()}/valuations`,
  );
  protected readonly adding = signal(false);
  protected readonly removing = signal<string | null>(null);
  protected readonly error = signal<string | null>(null);
  protected readonly busy = signal(false);

  constructor() {
    reloadWithCurrency(() => this.valuations.reload());
    effect((onCleanup) => {
      const waiting =
        this.valuations.hasValue() &&
        this.valuations.value().some((each) => each.reporting.state === 'WAITING');
      if (waiting) {
        const timer = setInterval(() => this.valuations.reload(), POLL_MILLISECONDS);
        onCleanup(() => clearInterval(timer));
      }
    });
  }

  protected rate(value: number): string {
    return new Intl.NumberFormat(locale(), { maximumSignificantDigits: 6 }).format(value);
  }

  protected add(): void {
    this.error.set(null);
    this.adding.set(true);
  }

  protected record(valuation: ValuationInput): Promise<void> {
    return this.run(() => this.api.record(this.cymbalId(), valuation));
  }

  protected remove(valuation: Valuation): Promise<void> {
    return this.run(() => this.api.remove(valuation.id));
  }

  protected convertAgain(valuation: Valuation): Promise<void> {
    return this.run(() => this.api.convertAgain(valuation.id));
  }

  private async run(action: () => Promise<unknown>): Promise<void> {
    if (this.busy()) {
      return;
    }
    this.busy.set(true);
    this.error.set(null);
    try {
      await action();
      this.adding.set(false);
      this.removing.set(null);
      this.valuations.reload();
    } catch (error) {
      this.error.set(describeError(error));
    } finally {
      this.busy.set(false);
    }
  }
}
