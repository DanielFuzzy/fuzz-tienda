import { HttpClient, httpResource } from '@angular/common/http';
import { Component, computed, effect, inject, input, linkedSignal, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import { describeError } from '../../core/api/problem';
import { TranslatePipe, t } from '../../shared/i18n/i18n';
import { Money, formatMoney } from '../../shared/money';
import { CYMBAL_TYPES, CymbalModel, CymbalType, GRADES, Grade } from '../collection/collection.api';
import { PriceEvidence } from '../pricing/price-evidence';
import {
  CONFIDENCES,
  DraftPriceView,
  KnownDraft,
  PricedCymbal,
  PricingApi,
  Prospect,
  REASONS,
} from '../pricing/pricing.api';
import { ProfitFigures } from '../pricing/profit-figures';
import { Offer } from './scout.api';

const LOOK_AGAIN = 4000;
/** A search ends within minutes. After this, the owner can still look again. */
const MOST_LOOKS = 100;
const STILL_TYPING = 400;

const words = (text: string) =>
  text
    .toLowerCase()
    .split(/[^\p{L}\p{N}]+/u)
    .filter(Boolean);

/** The one model of the catalog whose whole name stands in a title, or null if it isn't clear. */
export function modelIn(
  title: string | null,
  inches: number | null,
  models: readonly CymbalModel[],
): CymbalModel | null {
  const said = new Set(words(title ?? ''));
  const named = (model: CymbalModel) =>
    new Set(words(`${model.manufacturerName} ${model.productLine} ${model.name}`));
  const fitting = models
    .filter((model) => model.diameterInches === inches)
    .map((model) => ({ model, names: named(model) }))
    .filter(({ names }) => [...names].every((word) => said.has(word)))
    .sort((one, other) => other.names.size - one.names.size);
  const [best, next] = fitting;
  return best && best.names.size !== next?.names.size ? best.model : null;
}

type Outlook = 'GAIN' | 'UNSURE' | 'LOSS';

/**
 * What a find would leave if the owner bought it and sold it in Mexico. The price is worked out as
 * for a cymbal before it is registered. The owner names the model, because nothing of the listing
 * may go into a price or to an AI.
 */
@Component({
  selector: 'cv-find-profit',
  imports: [PriceEvidence, ProfitFigures, RouterLink, TranslatePipe],
  templateUrl: './find-profit.html',
  styleUrl: './find-profit.scss',
})
export class FindProfit {
  private readonly http = inject(HttpClient);
  private readonly pricing = inject(PricingApi);

  readonly offer = input.required<Offer>();

  protected readonly types = (Object.keys(CYMBAL_TYPES) as CymbalType[]).map((type) => ({
    type,
    name: () => CYMBAL_TYPES[type],
  }));
  protected readonly grades = (Object.keys(GRADES) as Grade[]).map((grade) => ({
    grade,
    name: () => GRADES[grade],
  }));
  protected readonly confidences = CONFIDENCES;
  protected readonly reasons = REASONS;
  protected readonly describeError = describeError;

  protected readonly open = signal(false);
  protected readonly cost = computed(() => this.offer().quote?.totalInPesos ?? null);

  /** What the owner asked before, which is kept under the id of the find. */
  private readonly id = computed(() => this.offer().id);
  protected readonly known = httpResource<KnownDraft>(() =>
    this.open() ? `/api/draft-prices/${this.id()}` : undefined,
  );
  protected readonly models = httpResource<CymbalModel[]>(
    () => (this.open() ? '/api/cymbal-models' : undefined),
    { defaultValue: [] },
  );
  private readonly latest = linkedSignal<KnownDraft | undefined, KnownDraft | null>({
    source: () => (this.known.hasValue() ? this.known.value() : undefined),
    computation: (known) => (known?.price ? known : null),
  });
  protected readonly view = computed<DraftPriceView | null>(() => this.latest()?.price ?? null);
  protected readonly named = computed(() => this.latest()?.cymbal ?? null);
  protected readonly renaming = signal(false);

  /** What the form starts with. The owner looks at it before anything is searched. */
  protected readonly start = computed(() => {
    const named = this.named();
    if (named) {
      return named;
    }
    const { title, quote } = this.offer();
    const inches = quote?.diameterInches ?? null;
    const model = this.models.hasValue() ? modelIn(title, inches, this.models.value()) : null;
    return {
      manufacturer: model?.manufacturerName ?? '',
      productLine: model?.productLine ?? '',
      modelName: model?.name ?? '',
      type: model?.type ?? quote?.type ?? '',
      diameterInches: inches,
      grade: null,
    };
  });
  protected readonly makers = computed(() => this.names((model) => model.manufacturerName));
  protected readonly lines = computed(() => this.names((model) => model.productLine));

  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);
  /** The price that the owner would ask instead. */
  protected readonly own = linkedSignal({ source: this.named, computation: () => '' });
  private readonly prices = computed(() => {
    const own = Number(this.own());
    const made = this.view()?.suggestion;
    return own > 0
      ? [own]
      : made && made.price !== null
        ? [made.price, made.lowest!, made.highest!]
        : [];
  });
  private readonly tried = signal<{ key: string; prospect: Prospect } | null>(null);
  private readonly key = computed(() => JSON.stringify([this.cost()?.amount, this.prices()]));
  protected readonly prospect = computed(() => {
    const tried = this.tried();
    return tried?.key === this.key() ? tried.prospect : null;
  });
  protected readonly outlook = computed<Outlook | null>(() => {
    const profits = this.prospect()?.profits;
    if (!profits) {
      return null;
    }
    const [expected, lowest] = profits.map((each) => each.net ?? each.gross);
    return expected <= 0 ? 'LOSS' : (lowest ?? expected) <= 0 ? 'UNSURE' : 'GAIN';
  });
  /** Empty for a price of the owner, which has no range. */
  protected readonly range = computed(() => {
    const [expected, lowest, highest] = this.prospect()?.profits ?? [];
    return lowest && highest
      ? [
          { name: t('Low'), profit: lowest },
          { name: t('Recommended'), profit: expected },
          { name: t('High'), profit: highest },
        ]
      : [];
  });
  /** What it cost is known here, but not where the price is worked out. */
  protected readonly remarks = computed(
    () => this.view()?.suggestion.reasons.filter((each) => each !== 'COST_UNKNOWN') ?? [],
  );
  private readonly looks = signal(0);

  constructor() {
    effect((onCleanup) => {
      if (this.open() && this.view()?.research.searching && this.looks() < MOST_LOOKS) {
        const timer = setTimeout(() => void this.look(), LOOK_AGAIN);
        onCleanup(() => clearTimeout(timer));
      }
    });
    effect((onCleanup) => {
      const cost = this.cost();
      const prices = this.prices();
      const key = this.key();
      if (this.open() && cost && prices.length) {
        const timer = setTimeout(
          () => void this.tryOut(key, cost.amount, prices),
          this.own() ? STILL_TYPING : 0,
        );
        onCleanup(() => clearTimeout(timer));
      }
    });
  }

  protected money(amount: number): string {
    return formatMoney({ amount, currency: 'MXN' });
  }

  protected formatted(amount: Money): string {
    return formatMoney(amount);
  }

  protected estimate(form: HTMLFormElement): Promise<void> {
    const field = (name: string) =>
      (form.elements.namedItem(name) as HTMLInputElement | HTMLSelectElement).value.trim();
    const cymbal: PricedCymbal = {
      manufacturer: field('manufacturer'),
      productLine: field('productLine'),
      modelName: field('modelName'),
      type: field('type'),
      diameterInches: Number(field('diameter')),
      grade: field('grade') || null,
      defects: 0,
      paid: null,
    };
    return this.act(async () => {
      const price = await this.pricing.describeDraft(this.id(), cymbal);
      this.latest.set({ cymbal, price });
      this.looks.set(0);
      this.renaming.set(false);
    });
  }

  protected search(): Promise<void> {
    return this.act(async () => {
      await this.pricing.searchForDraft(this.id());
      this.looks.set(0);
      await this.look();
    });
  }

  private async look(): Promise<void> {
    const id = this.id();
    try {
      const known = await firstValueFrom(this.http.get<KnownDraft>(`/api/draft-prices/${id}`));
      if (id === this.id() && known.price) {
        this.latest.set(known);
      }
    } catch {
      // The next look may get through.
    }
    this.looks.update((count) => count + 1);
  }

  private async tryOut(key: string, cost: number, prices: number[]): Promise<void> {
    try {
      this.tried.set({ key, prospect: await this.pricing.prospect('MEXICO', cost, prices) });
      this.error.set(null);
    } catch (error) {
      this.error.set(describeError(error));
    }
  }

  private async act(step: () => Promise<void>): Promise<void> {
    this.busy.set(true);
    this.error.set(null);
    try {
      await step();
    } catch (error) {
      this.error.set(describeError(error));
    } finally {
      this.busy.set(false);
    }
  }

  private names(of: (model: CymbalModel) => string): string[] {
    return this.models.hasValue() ? [...new Set(this.models.value().map(of))].sort() : [];
  }
}
