import { httpResource } from '@angular/common/http';
import { Component, inject, input, output, signal } from '@angular/core';
import { describeError } from '../../core/api/problem';
import { LocalDatePipe, TranslatePipe } from '../../shared/i18n/i18n';
import { formatMoney } from '../../shared/money';
import { SaleForm } from './sale-form';
import { Sale, SaleHistory, SaleInput, SalesApi } from './sales.api';

/** What one cymbal was really sold for, and every price that was asked for it. */
@Component({
  selector: 'cv-cymbal-sales',
  imports: [LocalDatePipe, SaleForm, TranslatePipe],
  templateUrl: './cymbal-sales.html',
  styleUrl: './cymbal-sales.scss',
})
export class CymbalSales {
  private readonly api = inject(SalesApi);

  readonly cymbalId = input.required<string>();
  readonly changed = output<void>();

  protected readonly describeError = describeError;
  protected readonly money = formatMoney;
  protected readonly history = httpResource<SaleHistory>(
    () => `/api/cymbals/${this.cymbalId()}/sales`,
  );
  /** A sale to correct, or "new". */
  protected readonly writing = signal<Sale | 'new' | null>(null);
  protected readonly removing = signal<string | null>(null);
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);

  protected left(sale: Sale): string {
    return formatMoney({ amount: sale.received, currency: sale.details.price.currency });
  }

  protected save(input: SaleInput): Promise<void> {
    const sale = this.writing();
    return this.run(() =>
      sale && sale !== 'new'
        ? this.api.correctSale(sale, input)
        : this.api.recordSale(this.cymbalId(), input),
    );
  }

  protected remove(sale: Sale): Promise<void> {
    return this.run(() => this.api.removeSale(sale));
  }

  private async run(action: () => Promise<unknown>): Promise<void> {
    if (this.busy()) {
      return;
    }
    this.busy.set(true);
    this.error.set(null);
    try {
      await action();
      this.writing.set(null);
      this.removing.set(null);
      this.history.reload();
      this.changed.emit();
    } catch (error) {
      this.error.set(describeError(error));
    } finally {
      this.busy.set(false);
    }
  }
}
