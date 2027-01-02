import { KeyValuePipe } from '@angular/common';
import { Typed } from '../../shared/unsaved';
import { Component, computed, inject, input, linkedSignal, output, signal } from '@angular/core';
import { describeError } from '../../core/api/problem';
import { FromServerPipe, TranslatePipe, t } from '../../shared/i18n/i18n';
import { readEbayLink } from './ebay-link';
import {
  CATEGORIES,
  CONDITIONS,
  CRITERIA,
  Category,
  Condition,
  Criteria,
  CriterionSupport,
  FORMATS,
  Format,
  PRIORITIES,
  Priority,
  Provider,
  SUPPORT,
  Schedule,
  ScoutApi,
  SearchDefinition,
  SearchInput,
  Subscription,
  SubscriptionInput,
} from './scout.api';

/** A source as it is being written: a new one, or a change of one that exists. */
interface Source extends SubscriptionInput {
  existing: Subscription | null;
}

function zone(): string {
  try {
    return Intl.DateTimeFormat().resolvedOptions().timeZone || 'UTC';
  } catch {
    return 'UTC';
  }
}

/**
 * Cymbals are priced delivered in Mexico through Estafeta's address in Laredo, so eBay is asked for
 * the shipping there. Other equipment is shipped to Mexico.
 */
const LAREDO = { shipsToCountry: 'US', shipsToPostalCode: '78041' } as const;
const MEXICO = { shipsToCountry: 'MX', shipsToPostalCode: null } as const;

const at = (c: Criteria, place: typeof LAREDO | typeof MEXICO) =>
  c.shipsToCountry === place.shipsToCountry && c.shipsToPostalCode === place.shipsToPostalCode;

function fresh(): SearchInput {
  return {
    name: '',
    notes: null,
    priority: 'NORMAL',
    criteria: {
      category: 'CYMBALS',
      keywords: null,
      brand: null,
      model: null,
      size: null,
      minCondition: null,
      minPrice: null,
      maxPrice: null,
      currency: 'USD',
      itemCountry: null,
      ...LAREDO,
      buyingFormats: [],
      leftOut: [],
    },
  };
}

/** Six hours, because eBay hides what is older. */
function schedule(): Schedule {
  return { kind: 'EVERY_HOURS', hours: 6, at: null, zone: zone() };
}

const empty = (value: string) => (value.trim() === '' ? null : value.trim());
const amount = (value: string) => (value.trim() === '' ? null : Number(value));

/** Describes a search in words of no marketplace, and where and how often it runs. */
@Component({
  selector: 'cv-search-form',
  imports: [Typed, FromServerPipe, KeyValuePipe, TranslatePipe],
  templateUrl: './search-form.html',
  styleUrl: './search-form.scss',
})
export class SearchForm {
  private readonly api = inject(ScoutApi);

  /** Null for a new one. */
  readonly search = input<SearchDefinition | null>(null);
  readonly providers = input<Provider[]>([]);
  readonly saved = output();
  readonly left = output();

  protected readonly categories = Object.entries(CATEGORIES).map(([value, label]) => ({
    value,
    label,
  }));
  protected readonly conditions = (Object.keys(CONDITIONS) as Condition[])
    .filter((one) => one !== 'USED')
    .map((value) => ({ value, label: CONDITIONS[value] }));
  protected readonly formats = (Object.keys(FORMATS) as Format[]).map((value) => ({
    value,
    label: FORMATS[value],
  }));
  protected readonly priorities = (Object.keys(PRIORITIES) as Priority[]).map((value) => ({
    value,
    label: PRIORITIES[value],
  }));
  protected readonly criteriaNames = CRITERIA;
  protected readonly supportNames = SUPPORT;
  protected readonly hours = Array.from({ length: 23 }, (_, i) => i + 1);

  protected readonly input = linkedSignal<SearchInput>(() => {
    const known = this.search();
    return known
      ? {
          name: known.name,
          notes: known.notes,
          priority: known.priority,
          criteria: { ...known.criteria },
        }
      : fresh();
  });
  protected readonly sources = linkedSignal<Source[]>(() => {
    const known = this.search();
    if (known) {
      return known.subscriptions
        .filter((one) => one.state !== 'ARCHIVED')
        .map((one) => ({
          provider: one.provider,
          marketplace: one.marketplace,
          settings: { ...one.settings },
          schedule: { ...one.schedule },
          existing: one,
        }));
    }
    return [];
  });
  protected readonly support = signal<Record<string, CriterionSupport[]> | null>(null);
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);

  protected readonly providerList = computed(() => this.providers());

  /** The words to leave out as they are typed, with commas between them. */
  protected readonly unwanted = linkedSignal(
    () => this.search()?.criteria.leftOut.join(', ') ?? '',
  );

  /** What a link says and a search here can't. Null until one was read. */
  protected readonly leftOut = signal<string[] | null>(null);
  protected readonly badLink = signal(false);

  /** Fills in the form. Nothing is saved, and nothing is asked from eBay. */
  protected readLink(address: string): void {
    const provider = this.providers().find((one) => one.key === 'ebay');
    const read = readEbayLink(address);
    this.badLink.set(!read);
    this.leftOut.set(read?.left ?? null);
    if (!read) {
      return;
    }
    this.describe({ ...read.criteria, model: null, size: null });
    this.unwanted.set(read.criteria.leftOut.join(', '));
    this.write({ name: this.input().name.trim() || read.name });
    if (provider) {
      this.sources.set([
        {
          provider: provider.key,
          marketplace: read.marketplace,
          settings: read.settings,
          schedule: schedule(),
          existing: null,
        },
      ]);
    }
  }

  protected criteria(): Criteria {
    const leftOut = this.unwanted()
      .split(',')
      .map((word) => word.trim())
      .filter(Boolean);
    return { ...this.input().criteria, leftOut };
  }

  protected write(change: Partial<SearchInput>): void {
    this.input.update((before) => ({ ...before, ...change }));
  }

  protected describe(change: Partial<Criteria>): void {
    this.input.update((before) => ({ ...before, criteria: { ...before.criteria, ...change } }));
    this.support.set(null);
  }

  protected text(field: keyof Criteria, value: string): void {
    this.describe({ [field]: empty(value) } as Partial<Criteria>);
  }

  protected country(field: 'itemCountry' | 'shipsToCountry', value: string): void {
    this.describe({ [field]: empty(value)?.toUpperCase() ?? null });
  }

  protected price(field: 'minPrice' | 'maxPrice', value: string): void {
    this.describe({ [field]: amount(value) });
  }

  /** Moves the place of delivery along while it is still the one that the form suggested. */
  protected category(value: string): void {
    const before = this.criteria();
    const category = value as Category;
    const place =
      category === 'CYMBALS' && at(before, MEXICO)
        ? LAREDO
        : category !== 'CYMBALS' && at(before, LAREDO)
          ? MEXICO
          : {};
    this.describe({ category, ...place });
  }

  protected condition(value: string): void {
    this.describe({ minCondition: (value || null) as Condition | null });
  }

  protected toggleFormat(format: Format, on: boolean): void {
    const now = this.criteria().buyingFormats.filter((one) => one !== format);
    this.describe({ buyingFormats: on ? [...now, format] : now });
  }

  protected addSource(): void {
    const provider = this.providers()[0];
    if (!provider) {
      return;
    }
    this.sources.update((before) => [
      ...before,
      {
        provider: provider.key,
        marketplace: provider.marketplaces[0]?.id ?? '',
        settings: {},
        schedule: schedule(),
        existing: null,
      },
    ]);
  }

  protected removeNew(index: number): void {
    this.sources.update((before) => before.filter((_, i) => i !== index));
  }

  protected changeSource(index: number, change: Partial<Source>): void {
    this.sources.update((before) =>
      before.map((one, i) => (i === index ? { ...one, ...change } : one)),
    );
  }

  protected chooseProvider(index: number, key: string): void {
    const provider = this.providers().find((one) => one.key === key);
    this.changeSource(index, {
      provider: key,
      marketplace: provider?.marketplaces[0]?.id ?? '',
      settings: {},
    });
  }

  protected setting(index: number, key: string, value: string): void {
    const settings = { ...this.sources()[index].settings };
    if (value.trim()) {
      settings[key] = value.trim();
    } else {
      delete settings[key];
    }
    this.changeSource(index, { settings });
  }

  protected timing(index: number, change: Partial<Schedule>): void {
    const current = this.sources()[index].schedule;
    const next = { ...current, ...change };
    if (next.kind === 'DAILY') {
      next.hours = null;
      next.at = next.at ?? '08:00';
    } else {
      next.at = null;
      next.hours = next.hours ?? 6;
    }
    this.changeSource(index, { schedule: next });
  }

  protected providerOf(source: Source): Provider | undefined {
    return this.providers().find((one) => one.key === source.provider);
  }

  protected async check(): Promise<void> {
    this.error.set(null);
    try {
      this.support.set(await this.api.translate(this.criteria()));
    } catch (error) {
      this.error.set(describeError(error));
    }
  }

  protected nameOf(key: string): string {
    return this.providers().find((one) => one.key === key)?.name ?? key;
  }

  protected async save(): Promise<void> {
    const input = { ...this.input(), criteria: this.criteria() };
    if (!input.name.trim()) {
      this.error.set(t('Give the search a name.'));
      return;
    }
    this.busy.set(true);
    this.error.set(null);
    try {
      const known = this.search();
      const sources = this.sources();
      const plain = (source: Source): SubscriptionInput => ({
        provider: source.provider,
        marketplace: source.marketplace,
        settings: source.settings,
        schedule: source.schedule,
      });
      if (!known) {
        await this.api.create(input, sources.map(plain));
      } else {
        await this.api.edit(known.id, known.version, input);
        for (const source of sources) {
          if (source.existing) {
            const before = source.existing;
            const changed =
              before.marketplace !== source.marketplace ||
              JSON.stringify(before.settings) !== JSON.stringify(source.settings) ||
              JSON.stringify(before.schedule) !== JSON.stringify(source.schedule);
            if (changed) {
              await this.api.change(before, plain(source));
            }
          } else {
            await this.api.subscribe(known.id, plain(source));
          }
        }
      }
      this.saved.emit();
    } catch (error) {
      this.error.set(describeError(error));
    }
    this.busy.set(false);
  }
}
