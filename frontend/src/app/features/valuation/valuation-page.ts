import { httpResource } from '@angular/common/http';
import { Component, computed, effect } from '@angular/core';
import { RouterLink } from '@angular/router';
import { describeError } from '../../core/api/problem';
import { approximately, formatDifference, formatMoney, inBoth } from '../../shared/money';
import { reloadWithCurrency } from '../../shared/reporting-currency';
import { PaidAndEstimated, PaidAndEstimatedChart } from './paid-and-estimated';
import { CONFIDENCES, CymbalValue, ValuationSummary } from './valuation.api';
import { LocalDatePipe, TranslatePipe } from '../../shared/i18n/i18n';

const POLL_MILLISECONDS = 2500;
const YEAR = 365 * 24 * 60 * 60 * 1000;

/** What the collection might be worth, beside what it cost. */
@Component({
  selector: 'cv-valuation-page',
  imports: [TranslatePipe, LocalDatePipe, PaidAndEstimatedChart, RouterLink],
  templateUrl: './valuation-page.html',
  styleUrl: '../acquisitions/acquisitions-page.scss',
})
export class ValuationPage {
  protected readonly describeError = describeError;
  protected readonly inBoth = inBoth;
  protected readonly confidences = CONFIDENCES;
  protected readonly summary = httpResource<ValuationSummary>(() => '/api/valuations/summary');

  protected readonly compared = computed<PaidAndEstimated[]>(() =>
    (this.summary.hasValue() ? this.summary.value().values : []).flatMap((each) =>
      each.paid && each.latest.reporting.amount
        ? [
            {
              id: each.cymbal.id,
              name: each.cymbal.displayName,
              paid: each.paid.amount,
              estimated: each.latest.reporting.amount.amount,
            },
          ]
        : [],
    ),
  );

  /** Costs are converted like estimates, so one of either is enough. */
  private readonly converted = computed(
    () =>
      this.summary.hasValue() &&
      this.summary.value().values.some((each) => each.latest.reporting.state === 'CONVERTED'),
  );

  constructor() {
    reloadWithCurrency(() => this.summary.reload());
    effect((onCleanup) => {
      const waiting =
        this.summary.hasValue() &&
        this.summary.value().values.some((each) => each.latest.reporting.state === 'WAITING');
      if (waiting) {
        const timer = setInterval(() => this.summary.reload(), POLL_MILLISECONDS);
        onCleanup(() => clearInterval(timer));
      }
    });
  }

  protected amount(value: number): string {
    return (this.converted() ? approximately : formatMoney)({
      amount: value,
      currency: this.summary.value()!.reportingCurrency!,
    });
  }

  protected difference(paid: number, estimated: number): string {
    return formatDifference({
      amount: estimated - paid,
      currency: this.summary.value()!.reportingCurrency!,
    });
  }

  protected outdated(value: CymbalValue): boolean {
    return Date.now() - Date.parse(value.latest.valuedOn) > YEAR;
  }
}
