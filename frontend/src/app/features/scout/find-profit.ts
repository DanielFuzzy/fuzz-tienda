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
  PartlyKnown,
  PricedCymbal,
  PricingApi,
  Profit,
  Prospect,
  REASONS,
} from '../pricing/pricing.api';
import { ProfitFigures } from '../pricing/profit-figures';
import { ScanNote } from '../ingestion/scan-note';
import { CymbalReading, DAMAGES, Offer, ScoutApi } from './scout.api';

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

/** The cymbal as the server wants it, or null while something is missing. */
function whole(cymbal: PartlyKnown): PricedCymbal | null {
  const { manufacturer, productLine, modelName, type, diameterInches, grade, defects } = cymbal;
  return manufacturer && productLine && modelName && type && diameterInches
    ? { manufacturer, productLine, modelName, type, diameterInches, grade, defects, paid: null }
    : null;
}

/**
 * What a find would leave if the owner bought it and sold it in Mexico. The listing is read by
 * fixed rules, and the price follows by itself when it names the cymbal. The owner corrects it with
 * a typed or spoken note, or by hand. The pictures and texts of the listing go to no AI.
 */
@Component({
  selector: 'cv-find-profit',
  imports: [PriceEvidence, ProfitFigures, RouterLink, ScanNote, TranslatePipe],
  templateUrl: './find-profit.html',
  styleUrl: './find-profit.scss',
  host: { '[class.wide]': 'open()' },
})
export class FindProfit {
  private readonly http = inject(HttpClient);
  private readonly pricing = inject(PricingApi);
  private readonly scout = inject(ScoutApi);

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

  protected readonly open = signal(false);
  protected readonly canNote = computed(() => this.latest()?.notes ?? false);
  protected readonly canSpeak = computed(() => this.latest()?.speech ?? false);
  protected readonly cost = computed(() => this.offer().quote?.totalInPesos ?? null);

  /** What the owner asked before is kept under the id of the find. */
  private readonly id = computed(() => this.offer().id);
  protected readonly models = httpResource<CymbalModel[]>(
    () => (this.open() ? '/api/cymbal-models' : undefined),
    { defaultValue: [] },
  );
  private readonly latest = signal<KnownDraft | null>(null);
  protected readonly view = computed<DraftPriceView | null>(() => this.latest()?.price ?? null);
  protected readonly named = computed(() => this.latest()?.cymbal ?? null);
  protected readonly reading = signal<CymbalReading | null>(null);
  /** After a note that still leaves something open. */
  private readonly noted = signal<PartlyKnown | null>(null);
  protected readonly begun = signal(false);
  protected readonly renaming = signal(false);
  protected readonly damages = DAMAGES;
  protected readonly gradeNames = GRADES as Record<string, string>;

  protected readonly note = signal('');
  protected readonly speaking = signal(false);

  /** What is known so far, which the form starts with and a note corrects. */
  protected readonly start = computed<PartlyKnown>(() => {
    const known = this.noted() ?? this.named();
    if (known) {
      return known;
    }
    const { title, quote } = this.offer();
    const read = this.reading();
    const fromListing = read && {
      manufacturer: read.manufacturer,
      productLine: read.productLine,
      modelName: read.modelName,
      type: read.type,
      diameterInches: read.diameterInches,
      grade: read.grade,
      defects: read.damage.length,
    };
    const inches = read?.diameterInches ?? quote?.diameterInches ?? null;
    const own = this.models.hasValue() ? modelIn(title, inches, this.models.value()) : null;
    if (own && !read?.productLine) {
      return {
        manufacturer: own.manufacturerName,
        productLine: own.productLine,
        modelName: own.name,
        type: own.type,
        diameterInches: inches,
        grade: read?.grade ?? null,
        defects: read?.damage.length ?? 0,
      };
    }
    return (
      fromListing ?? {
        manufacturer: null,
        productLine: null,
        modelName: null,
        type: quote?.type ?? null,
        diameterInches: inches,
        grade: null,
        defects: 0,
      }
    );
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
    const [expected, lowest] = profits.map((each) => this.kept(each));
    return expected <= 0 ? 'LOSS' : (lowest ?? expected) <= 0 ? 'UNSURE' : 'GAIN';
  });
  /** One bar for each price, from the lowest, all to the same scale. */
  protected readonly rows = computed(() => {
    const [expected, lowest, highest] = this.prospect()?.profits ?? [];
    if (!expected) {
      return [];
    }
    const named =
      lowest && highest
        ? [
            { name: t('Low'), profit: lowest },
            { name: t('Recommended'), profit: expected },
            { name: t('High'), profit: highest },
          ]
        : [{ name: t('Your price'), profit: expected }];
    // A loss reaches from the price to what was spent, so that can be the longest bar.
    const reach = ({ price, net, gross }: Profit) =>
      Math.max(price.amount, price.amount - (net ?? gross));
    const longest = Math.max(...named.map(({ profit }) => reach(profit)));
    return named.map(({ name, profit }) => {
      const left = this.kept(profit);
      const price = profit.price.amount;
      return {
        name,
        price,
        left,
        spentWidth: (100 * Math.min(price, price - left)) / longest,
        leftWidth: (100 * Math.abs(left)) / longest,
      };
    });
  });
  protected readonly anyLoss = computed(() => this.rows().some(({ left }) => left < 0));
  /** What it cost is known here, but not where the price is worked out. */
  protected readonly remarks = computed(
    () => this.view()?.suggestion.reasons.filter((each) => each !== 'COST_UNKNOWN') ?? [],
  );
  private readonly looks = signal(0);

  constructor() {
    effect(() => {
      const view = this.view();
      const id = this.id();
      if (view) {
        this.scout.estimates.update((all) => ({ ...all, [id]: view.suggestion.price }));
      }
    });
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

  /** After the costs of selling, as far as they are known. */
  protected kept({ net, gross }: Profit): number {
    return net ?? gross;
  }

  /** Cents would pretend that an estimate is exact. */
  protected whole(amount: number): string {
    return formatMoney({ amount: Math.round(amount), currency: 'MXN' }, true);
  }

  protected signed(amount: number): string {
    return (amount > 0 ? '+' : '') + this.whole(amount);
  }

  protected money(amount: number): string {
    return formatMoney({ amount, currency: 'MXN' });
  }

  protected formatted(amount: Money): string {
    return formatMoney(amount);
  }

  /** Shows what was worked out before, or else reads the listing and goes on by itself. */
  protected begin(): Promise<void> {
    this.open.set(true);
    return this.act(async () => {
      if (this.begun()) {
        return;
      }
      const known = await this.pricing.knownDraft(this.id());
      this.latest.set(known);
      if (!known.price) {
        this.reading.set(
          await firstValueFrom(
            this.http.post<CymbalReading>(
              `/api/marketwatch/opportunities/${this.id()}/reading`,
              null,
            ),
          ),
        );
        const cymbal = whole(this.start());
        if (cymbal && !this.reading()!.several) {
          await this.describe(cymbal);
        }
      }
      this.begun.set(true);
    });
  }

  protected estimate(form: HTMLFormElement): Promise<void> {
    const field = (name: string) =>
      (form.elements.namedItem(name) as HTMLInputElement | HTMLSelectElement).value.trim();
    return this.act(() =>
      this.describe({
        manufacturer: field('manufacturer'),
        productLine: field('productLine'),
        modelName: field('modelName'),
        type: field('type'),
        diameterInches: Number(field('diameter')),
        grade: field('grade') || null,
        defects: this.start().defects,
        paid: null,
      }),
    );
  }

  /** The note is understood first, and the price follows if nothing is missing any more. */
  protected tell(): Promise<void> {
    return this.act(async () => {
      const cymbal = await this.pricing.noteOnDraft(this.id(), this.start(), this.note());
      const ready = whole(cymbal);
      if (ready) {
        await this.describe(ready);
      } else {
        this.noted.set(cymbal);
      }
      this.note.set('');
    });
  }

  private async describe({ paid, ...cymbal }: PricedCymbal): Promise<void> {
    const price = await this.pricing.describeDraft(this.id(), { ...cymbal, paid });
    this.latest.update((known) => ({ notes: false, speech: false, ...known, cymbal, price }));
    this.noted.set(null);
    this.looks.set(0);
    this.renaming.set(false);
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
      const known = await this.pricing.knownDraft(id);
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
