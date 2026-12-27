import { httpResource } from '@angular/common/http';
import { Component, computed, effect, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { describeError } from '../../core/api/problem';
import { approximately, formatMoney, inBoth } from '../../shared/money';
import { ReportingCurrency, reloadWithCurrency } from '../../shared/reporting-currency';
import { Distribution } from '../dashboard/distribution';
import { Acquisition, AcquisitionSummary, Currencies, sourceLabel } from './acquisitions.api';
import { CurrencySelect } from './currency-select';
import { LocalDatePipe, TranslatePipe, t } from '../../shared/i18n/i18n';

const POLL_MILLISECONDS = 2500;

/** What the collection cost, when, and what is still missing. */
@Component({
  selector: 'cv-acquisitions-page',
  imports: [TranslatePipe, CurrencySelect, LocalDatePipe, Distribution, RouterLink],
  templateUrl: './acquisitions-page.html',
  styleUrl: './acquisitions-page.scss',
})
export class AcquisitionsPage {
  private readonly api = inject(ReportingCurrency);

  protected readonly describeError = describeError;
  protected readonly money = formatMoney;
  protected readonly inBoth = inBoth;
  protected readonly sourceLabel = sourceLabel;
  protected readonly currencies = httpResource<Currencies>(() => '/api/currencies');
  protected readonly summary = httpResource<AcquisitionSummary>(() => '/api/acquisitions/summary');
  protected readonly acquisitions = httpResource<Acquisition[]>(() => '/api/acquisitions');
  protected readonly error = signal<string | null>(null);

  protected readonly years = computed(() =>
    (this.summary.hasValue() ? this.summary.value().spentByYear : [])
      .filter((row) => row.amount > 0)
      .map((row) => ({ label: row.year?.toString() ?? t('Date unknown'), count: row.amount })),
  );
  private readonly converted = computed(
    () =>
      this.acquisitions.hasValue() &&
      this.acquisitions.value().some((each) => each.reporting.state === 'CONVERTED'),
  );
  protected readonly inReportingCurrency = (amount: number): string =>
    (this.converted() ? approximately : formatMoney)({
      amount,
      currency: this.summary.value()!.reportingCurrency!,
    });

  constructor() {
    reloadWithCurrency(() => {
      this.currencies.reload();
      this.reload();
    });
    effect((onCleanup) => {
      const waiting =
        this.acquisitions.hasValue() &&
        this.acquisitions.value().some((each) => each.reporting.state === 'WAITING');
      if (waiting) {
        const timer = setInterval(() => this.reload(), POLL_MILLISECONDS);
        onCleanup(() => clearInterval(timer));
      }
    });
  }

  protected async chooseCurrency(currency: string): Promise<void> {
    if (!currency) {
      return;
    }
    this.error.set(null);
    try {
      await this.api.choose(currency);
    } catch (error) {
      this.error.set(describeError(error));
    }
  }

  private reload(): void {
    this.summary.reload();
    this.acquisitions.reload();
  }
}
