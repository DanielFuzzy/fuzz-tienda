import {
  Component,
  DestroyRef,
  computed,
  effect,
  inject,
  input,
  linkedSignal,
  signal,
  untracked,
} from '@angular/core';
import { describeError } from '../../core/api/problem';
import { LocalDatePipe, TranslatePipe } from '../../shared/i18n/i18n';
import { formatMoney } from '../../shared/money';
import { PriceEvidence } from './price-evidence';
import {
  CONFIDENCES,
  DraftPriceView,
  PricedCymbal,
  PricingApi,
  Profit,
  REASONS,
} from './pricing.api';
import { ProfitFigures } from './profit-figures';

/** Long enough to type the next digit: another model starts a search that costs money. */
const STILL_TYPING = 1200;
const LOOK_AGAIN = 4000;
/** A search ends within minutes. After this, the owner can still look again. */
const MOST_LOOKS = 100;

/**
 * The selling price of a cymbal before it is registered. It is suggested without being asked, and
 * only counts once the owner has approved it.
 */
@Component({
  selector: 'cv-draft-price',
  imports: [LocalDatePipe, PriceEvidence, ProfitFigures, TranslatePipe],
  templateUrl: './draft-price.html',
  styleUrl: './draft-price.scss',
})
export class DraftPrice {
  private readonly api = inject(PricingApi);

  readonly draft = input.required<string>();
  /** Null while the model is not named completely. */
  readonly cymbal = input.required<PricedCymbal | null>();
  /** Whether the owner is typing one of its values. */
  readonly typing = input(false);

  protected readonly confidences = CONFIDENCES;
  protected readonly reasons = REASONS;
  // As text, because equal cymbals are different objects.
  private readonly wanted = computed(() => {
    const cymbal = this.cymbal();
    return cymbal && JSON.stringify(cymbal);
  });
  /** What the price depends on. What the cymbal cost changes nothing about its value. */
  private readonly valued = computed(() => {
    const cymbal = this.cymbal();
    return cymbal && JSON.stringify({ ...cymbal, paid: null });
  });
  private readonly answer = signal<{ valued: string; view: DraftPriceView } | null>(null);
  protected readonly view = computed(() => {
    const answer = this.answer();
    return answer && answer.valued === this.valued() ? answer.view : null;
  });
  /** The approved price, or null. Nothing is registered without it. */
  readonly approved = computed(() => this.view()?.decision?.approved ?? null);

  protected readonly editing = signal(false);
  /** What the owner typed for this model in this condition. */
  private readonly typed = linkedSignal<string | null, string | null>({
    source: this.valued,
    computation: () => null,
  });
  protected readonly amount = computed(() => {
    const typed = this.typed();
    const view = this.view();
    if (typed !== null || !view) {
      return typed ?? '';
    }
    const known = view.decision ? view.decision.approved : view.suggestion.price;
    return known === null ? '' : String(known);
  });
  protected readonly isSuggested = computed(
    () => this.view()?.suggestion.price === Number(this.amount() || Number.NaN),
  );
  protected readonly counted = computed(
    () =>
      this.view()?.suggestion.evidence.filter(
        (each) => each.use === 'COUNTED' || each.use === 'PART_OF_NEW',
      ).length ?? 0,
  );
  private readonly tried = signal<{ price: number; profit: Profit | null } | null>(null);
  /** Of the price in the field. */
  protected readonly profit = computed(() => {
    const view = this.view();
    const price = Number(this.amount());
    if (!view || !(price > 0)) {
      return null;
    }
    return view.profit?.price.amount === price
      ? view.profit
      : this.tried()?.price === price
        ? this.tried()!.profit
        : null;
  });
  protected readonly asking = signal(false);
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);

  private readonly looks = signal(0);
  /** One after another, so that the vault never goes back to an earlier description. */
  private queue: Promise<unknown> = Promise.resolve();
  private gone = false;

  constructor() {
    inject(DestroyRef).onDestroy(() => (this.gone = true));
    effect((onCleanup) => {
      const wanted = this.wanted();
      this.draft();
      if (!wanted) {
        return;
      }
      const timer = setTimeout(
        () => {
          this.looks.set(0);
          void this.ask();
        },
        untracked(this.typing) ? STILL_TYPING : 0,
      );
      onCleanup(() => clearTimeout(timer));
    });
    effect((onCleanup) => {
      if (this.view()?.research.searching && this.looks() < MOST_LOOKS) {
        const timer = setTimeout(() => {
          this.looks.update((count) => count + 1);
          void this.ask();
        }, LOOK_AGAIN);
        onCleanup(() => clearTimeout(timer));
      }
    });
    effect((onCleanup) => {
      const view = this.view();
      const price = Number(this.amount());
      if (view?.cost.total && price > 0 && view.profit?.price.amount !== price) {
        const timer = setTimeout(() => void this.tryOut(price), 400);
        onCleanup(() => clearTimeout(timer));
      }
    });
  }

  /** Asks for what is wanted by the time it is its turn. */
  private ask(): Promise<void> {
    return this.inTurn(async () => {
      const cymbal = this.cymbal();
      if (cymbal && !this.gone) {
        this.asking.set(true);
        await this.show(cymbal, this.api.describeDraft(this.draft(), cymbal));
      }
    }).finally(() => this.asking.set(false));
  }

  private async show(cymbal: PricedCymbal, view: Promise<DraftPriceView>): Promise<void> {
    this.answer.set({ valued: JSON.stringify({ ...cymbal, paid: null }), view: await view });
  }

  private async tryOut(price: number): Promise<void> {
    try {
      const { profit } = await this.api.tryOutDraft(this.draft(), price);
      this.tried.set({ price, profit });
    } catch {
      // Only the profit of this price stays unknown.
    }
  }

  protected money(amount: number): string {
    return formatMoney({ amount, currency: this.view()!.currency });
  }

  protected type(value: string): void {
    this.typed.set(value);
  }

  protected change(): void {
    this.typed.set(null);
    this.editing.set(true);
  }

  protected cancel(): void {
    this.typed.set(null);
    this.editing.set(false);
  }

  protected approve(): Promise<void> {
    const price = Number(this.amount());
    return price > 0 ? this.decide(price) : Promise.resolve();
  }

  protected reject(): Promise<void> {
    return this.decide(null);
  }

  /** The vault gets the cymbal as it is shown here, so that the price is for exactly that one. */
  private decide(price: number | null): Promise<void> {
    const cymbal = this.cymbal();
    return this.act(async () => {
      if (cymbal) {
        await this.show(cymbal, this.api.decideDraft(this.draft(), cymbal, price));
        this.typed.set(null);
        this.editing.set(false);
      }
    });
  }

  protected search(): Promise<void> {
    return this.act(async () => {
      await this.api.searchForDraft(this.draft());
      this.looks.set(0);
      void this.ask();
    });
  }

  protected again(): void {
    void this.ask();
  }

  private async act(action: () => Promise<void>): Promise<void> {
    this.busy.set(true);
    await this.inTurn(action);
    this.busy.set(false);
  }

  private inTurn(action: () => Promise<void>): Promise<void> {
    const turn = this.queue.then(async () => {
      this.error.set(null);
      try {
        await action();
      } catch (error) {
        this.error.set(describeError(error));
      }
    });
    this.queue = turn;
    return turn;
  }
}
