import { httpResource } from '@angular/common/http';
import { Component, effect, inject, input, output, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { describeError } from '../../core/api/problem';
import { approximately, formatMoney } from '../../shared/money';
import { reloadWithCurrency } from '../../shared/reporting-currency';
import { DeliveriesApi } from '../deliveries/deliveries.api';
import { AcquisitionEvidence } from '../media/acquisition-evidence';
import { AcquisitionForm } from './acquisition-form';
import {
  Acquisition,
  AcquisitionInput,
  AcquisitionsApi,
  Currencies,
  sourceLabel,
} from './acquisitions.api';
import { FromServerPipe, LocalDatePipe, TranslatePipe, locale, t } from '../../shared/i18n/i18n';

const POLL_MILLISECONDS = 2500;

/** How one cymbal came into the collection, what it cost, and the proof. */
@Component({
  selector: 'cv-cymbal-acquisition',
  imports: [
    RouterLink,
    FromServerPipe,
    TranslatePipe,
    AcquisitionEvidence,
    AcquisitionForm,
    LocalDatePipe,
  ],
  templateUrl: './cymbal-acquisition.html',
  styleUrl: './cymbal-acquisition.scss',
})
export class CymbalAcquisition {
  private readonly api = inject(AcquisitionsApi);
  private readonly deliveries = inject(DeliveriesApi);

  readonly cymbalId = input.required<string>();
  readonly readOnly = input(false);
  /** Whether something is on its way has changed. */
  readonly deliveryChanged = output<void>();
  /** What was paid may be different now. */
  readonly changed = output<void>();

  protected readonly describeError = describeError;
  protected readonly approximately = approximately;
  protected readonly sourceLabel = sourceLabel;
  protected readonly acquisitions = httpResource<Acquisition[]>(
    () => `/api/cymbals/${this.cymbalId()}/acquisitions`,
  );
  protected readonly currencies = httpResource<Currencies>(() => '/api/currencies');

  /** The id of the acquisition being edited, or "new". */
  protected readonly editing = signal<string | null>(null);
  protected readonly removing = signal<string | null>(null);
  protected readonly error = signal<string | null>(null);
  protected readonly busy = signal(false);

  constructor() {
    reloadWithCurrency(() => {
      this.currencies.reload();
      this.acquisitions.reload();
    });
    effect((onCleanup) => {
      const waiting =
        this.acquisitions.hasValue() &&
        this.acquisitions.value().some((each) => each.reporting.state === 'WAITING');
      if (waiting) {
        const timer = setInterval(() => this.acquisitions.reload(), POLL_MILLISECONDS);
        onCleanup(() => clearInterval(timer));
      }
    });
  }

  protected costs(acquisition: Acquisition): { label: string; value: string }[] {
    const { currency, price, shipping, feesAndTaxes, total } = acquisition;
    const extras = shipping !== null || feesAndTaxes !== null;
    const rows: [string, number | null][] = [
      [t('Price'), price],
      [t('Shipping'), shipping],
      [t('Fees and taxes'), feesAndTaxes],
      [t('Total'), extras ? (total?.amount ?? null) : null],
    ];
    return rows
      .filter((row): row is [string, number] => row[1] !== null)
      .map(([label, amount]) => ({ label, value: formatMoney({ amount, currency: currency! }) }));
  }

  protected reportingCurrency(): string | null {
    return this.currencies.hasValue() ? this.currencies.value().reporting : null;
  }

  /** Large and tiny rates both keep their meaningful digits. */
  protected rate(value: number): string {
    return new Intl.NumberFormat(locale(), { maximumSignificantDigits: 6 }).format(value);
  }

  protected edit(key: string | null): void {
    this.error.set(null);
    this.removing.set(null);
    this.editing.set(key);
  }

  /** The days follow in the card at the top of the page. */
  protected async follow(item: Acquisition): Promise<void> {
    this.busy.set(true);
    this.error.set(null);
    try {
      await this.deliveries.follow(item.id, {
        shipped: false,
        expectedFrom: null,
        expectedBy: null,
        carrier: null,
        trackingNumber: null,
      });
      this.acquisitions.reload();
      this.deliveryChanged.emit();
    } catch (error) {
      this.error.set(describeError(error));
    }
    this.busy.set(false);
  }

  reload(): void {
    this.acquisitions.reload();
  }

  protected record(details: AcquisitionInput): Promise<void> {
    return this.run(() => this.api.record(this.cymbalId(), details));
  }

  protected correct(acquisition: Acquisition, details: AcquisitionInput): Promise<void> {
    return this.run(() => this.api.correct(acquisition.id, acquisition.version, details));
  }

  protected remove(acquisition: Acquisition): Promise<void> {
    return this.run(() => this.api.remove(acquisition.id));
  }

  protected convertAgain(acquisition: Acquisition): Promise<void> {
    return this.run(() => this.api.convertAgain(acquisition.id));
  }

  protected convertByHand(acquisition: Acquisition, value: string): Promise<void> {
    const rate = Number(value);
    if (!(rate > 0)) {
      this.error.set(t('Enter a rate above zero.'));
      return Promise.resolve();
    }
    return this.run(() => this.api.convertByHand(acquisition.id, this.reportingCurrency()!, rate));
  }

  private async run(action: () => Promise<unknown>): Promise<void> {
    if (this.busy()) {
      return;
    }
    this.busy.set(true);
    this.error.set(null);
    try {
      await action();
      this.edit(null);
      this.acquisitions.reload();
      this.changed.emit();
    } catch (error) {
      this.error.set(describeError(error));
    } finally {
      this.busy.set(false);
    }
  }
}
