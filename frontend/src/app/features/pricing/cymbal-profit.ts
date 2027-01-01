import { httpResource } from '@angular/common/http';
import { Typed } from '../../shared/unsaved';
import { Component, inject, input, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { describeError } from '../../core/api/problem';
import { LocalDatePipe, TranslatePipe, locale } from '../../shared/i18n/i18n';
import { formatMoney } from '../../shared/money';
import { CurrencySelect } from '../acquisitions/currency-select';
import { MARKETS, Market, Pricing, PricingApi, Profit } from './pricing.api';
import { ProfitFigures } from './profit-figures';

const today = () => new Date().toLocaleDateString('sv');

/** What a cymbal cost and what it can bring in, for each market by itself. */
@Component({
  selector: 'cv-cymbal-profit',
  imports: [Typed, CurrencySelect, LocalDatePipe, ProfitFigures, RouterLink, TranslatePipe],
  templateUrl: './cymbal-profit.html',
  styleUrl: './cymbal-profit.scss',
})
export class CymbalProfit {
  private readonly api = inject(PricingApi);

  readonly cymbalId = input.required<string>();

  protected readonly describeError = describeError;
  protected readonly money = formatMoney;
  protected readonly markets = MARKETS;
  protected readonly today = today();
  protected readonly pricing = httpResource<Pricing>(
    () => `/api/cymbals/${this.cymbalId()}/pricing`,
  );
  /** What other prices would leave, by market. */
  protected readonly tried = signal<Partial<Record<Market, Profit>>>({});
  protected readonly spending = signal(false);
  protected readonly currency = signal('MXN');
  protected readonly removing = signal<string | null>(null);
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);

  /** For the page, when a purchase or a sale has changed. */
  reload(): void {
    this.tried.set({});
    this.pricing.reload();
  }

  protected rate(value: number): string {
    return new Intl.NumberFormat(locale(), { maximumSignificantDigits: 6 }).format(value);
  }

  protected tryOut(market: Market, price: string): Promise<void> {
    return this.run(async () => {
      const profit = await this.api.tryOut(this.cymbalId(), market, Number(price));
      this.tried.update((tried) => ({ ...tried, [market]: profit }));
    });
  }

  protected spend(purpose: string, amount: string, spentOn: string): Promise<void> {
    return this.run(async () => {
      await this.api.spend(this.cymbalId(), {
        purpose: purpose.trim(),
        amount: Number(amount),
        currency: this.currency(),
        spentOn,
      });
      this.spending.set(false);
      this.reload();
    });
  }

  protected remove(id: string): Promise<void> {
    return this.run(async () => {
      await this.api.removeExpense(id);
      this.removing.set(null);
      this.reload();
    });
  }

  private async run(action: () => Promise<void>): Promise<void> {
    if (this.busy()) {
      return;
    }
    this.busy.set(true);
    this.error.set(null);
    try {
      await action();
    } catch (error) {
      this.error.set(describeError(error));
    } finally {
      this.busy.set(false);
    }
  }
}
