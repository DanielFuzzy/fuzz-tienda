import { HttpClient, httpResource } from '@angular/common/http';
import { Component, computed, effect, inject, input, signal } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { describeError } from '../../core/api/problem';
import { LocalDatePipe, TranslatePipe } from '../../shared/i18n/i18n';
import { formatMoney } from '../../shared/money';
import { PricingApi, type Prospect } from '../pricing/pricing.api';
import { LIKENESS, NamedCymbal, OwnPrices, Similar } from './own-prices';
import type { CymbalReading, Offer } from './scout.api';

const STILL_TYPING = 400;

/**
 * The owner's own selling price for a find, with the help of what the owner sold before. It is
 * kept, and asks no AI and searches nothing on the web (ADR 0071).
 */
@Component({
  selector: 'cv-own-price',
  imports: [LocalDatePipe, TranslatePipe],
  templateUrl: './own-price.html',
  styleUrl: './own-price.scss',
  host: { '[class.wide]': 'open() || saved()' },
})
export class OwnPriceForm {
  private readonly http = inject(HttpClient);
  private readonly pricing = inject(PricingApi);
  private readonly prices = inject(OwnPrices);

  readonly offer = input.required<Offer>();

  protected readonly likeness = LIKENESS;
  protected readonly open = signal(false);
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly saved = computed(() => this.prices.of(this.offer().id));

  /** Null while they are looked for. */
  protected readonly similar = signal<Similar[] | null>(null);
  private readonly cymbal = signal<NamedCymbal | null>(null);

  protected readonly typed = signal('');
  protected readonly price = computed(() => {
    const price = Number(this.typed());
    return price > 0 && Number.isFinite(price) ? price : null;
  });
  private readonly settled = signal<number | null>(null);
  /** What to show the profit of: what is typed, or else the saved price. */
  private readonly asked = computed(() =>
    this.open() ? this.price() : (this.saved()?.price ?? null),
  );
  private readonly prospect = httpResource<Prospect>(() => {
    const cost = this.offer().quote?.totalInPesos?.amount;
    const price = this.settled();
    return cost !== undefined && price !== null
      ? { url: '/api/pricing/markets/MEXICO/profit', params: { cost, price } }
      : undefined;
  });
  private readonly profit = computed(() =>
    this.settled() === this.asked() && this.prospect.hasValue()
      ? this.prospect.value().profits[0]
      : undefined,
  );
  protected readonly withoutCosts = computed(() => this.profit()?.sellingCostsComplete === false);
  protected readonly left = computed(() => {
    const profit = this.profit();
    return profit ? (profit.net ?? profit.gross) : null;
  });

  constructor() {
    effect((onCleanup) => {
      const price = this.asked();
      const timer = setTimeout(() => this.settled.set(price), this.open() ? STILL_TYPING : 0);
      onCleanup(() => clearTimeout(timer));
    });
  }

  protected pesos(amount: number): string {
    return formatMoney({ amount: Math.round(amount), currency: 'MXN' }, true);
  }

  protected signed(amount: number): string {
    return (amount > 0 ? '+' : '') + this.pesos(amount);
  }

  protected async begin(): Promise<void> {
    this.typed.set(String(this.saved()?.price ?? ''));
    this.error.set(null);
    this.open.set(true);
    if (this.similar() !== null) {
      return;
    }
    const { id } = this.offer();
    try {
      const cymbal = await this.read();
      this.cymbal.set(cymbal);
      this.similar.set(await this.prices.similar(id, cymbal));
    } catch (error) {
      // A price can be set all the same.
      this.similar.set([]);
      this.error.set(describeError(error));
    }
  }

  protected use(similar: Similar): void {
    this.typed.set(String(similar.price));
  }

  protected save(): Promise<void> {
    const price = this.price();
    return this.act(async () => {
      if (price !== null) {
        await this.prices.set(this.offer().id, price, this.cymbal() ?? this.fromQuote());
      }
    });
  }

  protected remove(): Promise<void> {
    return this.act(() => this.prices.remove(this.offer().id));
  }

  /** What the owner said for an estimate, or else what fixed rules read in the listing. */
  private async read(): Promise<NamedCymbal> {
    const known = (await this.pricing.knownDraft(this.offer().id)).cymbal;
    let said: NamedCymbal | null = known;
    if (!said) {
      try {
        said = await firstValueFrom(
          this.http.post<CymbalReading>(
            `/api/marketwatch/opportunities/${this.offer().id}/reading`,
            null,
          ),
        );
      } catch {
        // The type and the size of the quote still find something.
      }
    }
    const quote = this.fromQuote();
    return said
      ? {
          manufacturer: said.manufacturer,
          productLine: said.productLine,
          modelName: said.modelName,
          type: said.type ?? quote.type,
          diameterInches: said.diameterInches ?? quote.diameterInches,
        }
      : quote;
  }

  private fromQuote(): NamedCymbal {
    const quote = this.offer().quote;
    return {
      manufacturer: null,
      productLine: null,
      modelName: null,
      type: quote?.type ?? null,
      diameterInches: quote?.diameterInches ?? null,
    };
  }

  private async act(step: () => Promise<void>): Promise<void> {
    this.busy.set(true);
    this.error.set(null);
    try {
      await step();
      this.open.set(false);
    } catch (error) {
      this.error.set(describeError(error));
    } finally {
      this.busy.set(false);
    }
  }
}
