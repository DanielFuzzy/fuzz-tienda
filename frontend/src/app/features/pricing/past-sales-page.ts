import { httpResource } from '@angular/common/http';
import { Component, computed, inject, linkedSignal, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { describeError } from '../../core/api/problem';
import { LocalDatePipe, TranslatePipe, labels } from '../../shared/i18n/i18n';
import { formatMoney } from '../../shared/money';
import {
  CYMBAL_TYPES,
  CymbalModel,
  CymbalType,
  GRADES,
  Grade,
  options,
} from '../collection/collection.api';
import { ReadList, ReadSale, asInCatalog, readSales } from './past-sales.reader';
import { MARKETS, MARKET_CURRENCIES, Market, PastSale, PricingApi } from './pricing.api';

const DOUBTS = labels({
  DATE_GUESSED: 'A date can be read as day/month or month/day. Check which one it is.',
  DATE_IMPOSSIBLE: 'A date in the list can’t be right, so it is left empty.',
  SOLD_BEFORE_BOUGHT:
    'In the list it was sold before it was bought, so the purchase is left empty.',
  MODEL_GUESSED: 'The brand or the line isn’t clear from the name. Please fill it in.',
});

type Named = Pick<ReadSale, 'brand' | 'line' | 'model' | 'type' | 'inches'>;

/** Brings in sales from before the vault. The owner checks each row, and only then is it saved. */
@Component({
  selector: 'cv-past-sales-page',
  imports: [LocalDatePipe, RouterLink, TranslatePipe],
  templateUrl: './past-sales-page.html',
  styleUrl: './past-sales-page.scss',
})
export class PastSalesPage {
  private readonly api = inject(PricingApi);

  protected readonly describeError = describeError;
  protected readonly markets = MARKETS;
  protected readonly currencies = MARKET_CURRENCIES;
  protected readonly marketNames = Object.keys(MARKETS) as Market[];
  protected readonly doubts = DOUBTS;
  protected readonly types = options(CYMBAL_TYPES);
  protected readonly grades = options(GRADES);
  protected readonly today = new Date().toLocaleDateString('sv');

  protected readonly found = httpResource<PastSale[]>(() => '/api/past-sales');
  private readonly models = httpResource<CymbalModel[]>(() => '/api/cymbal-models');
  /** Kept while a fresh answer is on its way. */
  protected readonly saved = linkedSignal<PastSale[] | undefined, PastSale[]>({
    source: () => (this.found.hasValue() ? this.found.value() : undefined),
    computation: (now, before) => now ?? before?.value ?? [],
  });
  protected readonly market = signal<Market>('MEXICO');
  protected readonly list = signal<ReadList | null>(null);
  private readonly settled = signal<ReadonlySet<string>>(new Set());
  /** What the owner called a cymbal once goes for the next one of that name. */
  private readonly corrected = signal<ReadonlyMap<string, Named>>(new Map());
  private readonly open = computed(() => {
    const done = new Set([...this.settled(), ...this.saved().map((each) => each.sale.sourceRow)]);
    return this.list()?.sales.filter((each) => !done.has(each.key)) ?? [];
  });
  protected readonly left = computed(() => this.open().length);
  protected readonly current = computed(() => {
    const [next] = this.open();
    if (!next) {
      return null;
    }
    const known = this.corrected().get(next.title.toLowerCase());
    return known
      ? { ...next, ...known, doubts: next.doubts.filter((each) => each !== 'MODEL_GUESSED') }
      : asInCatalog(next, this.models.hasValue() ? this.models.value() : []);
  });
  protected readonly removing = signal<string | null>(null);
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);

  protected money(amount: number, currency: string): string {
    return formatMoney({ amount, currency });
  }

  protected read(text: string): void {
    this.error.set(null);
    this.settled.set(new Set());
    this.list.set(readSales(text, this.today));
  }

  protected skip(key: string): void {
    this.error.set(null);
    this.settled.update((all) => new Set(all).add(key));
  }

  protected approve(sale: ReadSale, form: HTMLFormElement): Promise<void> {
    const entered = new FormData(form);
    const text = (name: string) => String(entered.get(name) ?? '').trim();
    const named = {
      brand: text('brand'),
      line: text('line'),
      model: text('model'),
      type: text('type') as CymbalType,
      inches: Number(text('inches')),
    };
    return this.run(async () => {
      await this.api.addPastSale({
        manufacturer: named.brand,
        productLine: named.line,
        modelName: named.model,
        type: named.type,
        diameterInches: named.inches,
        title: sale.title,
        sourceRow: sale.key,
        market: this.market(),
        soldOn: text('soldOn'),
        price: Number(text('price')),
        grade: (text('grade') || null) as Grade | null,
        boughtOn: text('boughtOn') || null,
        paid: text('paid') ? Number(text('paid')) : null,
      });
      this.corrected.update((all) => new Map(all).set(sale.title.toLowerCase(), named));
      this.settled.update((all) => new Set(all).add(sale.key));
      this.found.reload();
    });
  }

  protected remove({ sale }: PastSale): Promise<void> {
    return this.run(async () => {
      await this.api.removePastSale(sale.id);
      this.removing.set(null);
      this.found.reload();
    });
  }

  private async run(action: () => Promise<unknown>): Promise<void> {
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
