import { Injectable, signal } from '@angular/core';
import { ParamMap, Params } from '@angular/router';
import { language, text } from '../../shared/i18n/i18n';
import { CYMBAL_TYPES, CymbalType, GRADES, Grade } from '../collection/collection.api';
import { AVAILABILITIES, Availability, Exhibit, nameOf } from './showroom.api';

export const ORDERS = {
  NEWEST: text('Newest first'),
  NAME: text('Name'),
  AVAILABLE: text('Available first'),
  CHEAPEST: text('Lowest price first'),
  DEAREST: text('Highest price first'),
  SMALLEST: text('Smallest first'),
  LARGEST: text('Largest first'),
};
export type Order = keyof typeof ORDERS;

/** Within a list, any of the values will do. An empty list asks for nothing. */
export interface Wishes {
  text: string;
  brands: string[];
  sizes: number[];
  types: CymbalType[];
  grades: Grade[];
  availabilities: Availability[];
  /** Amounts are only compared within one currency. */
  price: { currency: string; min: number | null; max: number | null } | null;
}
export type Facet = keyof Wishes;

export const NOTHING: Wishes = {
  text: '',
  brands: [],
  sizes: [],
  types: [],
  grades: [],
  availabilities: [],
  price: null,
};

export const isActive = (wishes: Wishes, facet: Facet) =>
  facet === 'price' ? !!wishes.price : wishes[facet].length > 0;

const FACETS = Object.keys(NOTHING) as Facet[];
export const activeIn = (wishes: Wishes) => FACETS.filter((each) => isActive(wishes, each));

// --- The address ------------------------------------------------------------------------------

const amount = (written: string | null) =>
  written && Number.isFinite(+written) && +written >= 0 ? +written : null;

const known = <T extends string>(names: Record<T, string>, values: string[]) =>
  values.filter((each): each is T => Object.hasOwn(names, each));

/** Reads what others may have typed or shortened, so whatever makes no sense is left out. */
export function wishesFrom(params: ParamMap): Wishes {
  const min = amount(params.get('min'));
  const max = amount(params.get('max'));
  const currency = params.get('currency') ?? '';
  return {
    text: params.get('q') ?? '',
    brands: params.getAll('brand'),
    sizes: params
      .getAll('size')
      .map(Number)
      .filter((each) => each > 0),
    types: known(CYMBAL_TYPES, params.getAll('type')),
    grades: known(GRADES, params.getAll('condition')),
    availabilities: known(AVAILABILITIES, params.getAll('status')),
    price:
      /^[A-Z]{3}$/.test(currency) && (min !== null || max !== null) ? { currency, min, max } : null,
  };
}

export function paramsOf(wishes: Wishes): Params {
  const params: Params = {
    q: wishes.text,
    brand: wishes.brands,
    size: wishes.sizes,
    type: wishes.types,
    condition: wishes.grades,
    status: wishes.availabilities,
    currency: wishes.price?.currency,
    min: wishes.price?.min,
    max: wishes.price?.max,
  };
  return Object.fromEntries(
    Object.entries(params).filter(
      ([, value]) => value !== null && value !== undefined && value !== '' && value.length !== 0,
    ),
  );
}

export const orderFrom = (params: ParamMap): Order => {
  const order = params.get('sort') ?? '';
  return Object.hasOwn(ORDERS, order) ? (order as Order) : 'NEWEST';
};

// --- Searching --------------------------------------------------------------------------------

const plain = (written: string) =>
  written
    .normalize('NFD')
    .replace(/\p{Diacritic}/gu, '')
    .toLowerCase();

/** Words of a sentence that say nothing about which cymbal is meant. */
const FILLERS = new Set(
  (
    'a de del el la un una para con y o the of for with and or in ' +
    'platillo platillos cymbal cymbals pulgada pulgadas inch inches pulg'
  ).split(' '),
);

/** Also understands 16", 16'', "hihat", "hi hat" and plurals. */
function wordsOf(written: string): string[] {
  return plain(written)
    .replace(/["'″”’]+/g, ' ')
    .replace(/hi[\s-]*hats?\b/g, 'hihat')
    .split(/[\s,;]+/)
    .filter((word) => word && !FILLERS.has(word));
}

function mentions(one: Exhibit): (word: string) => boolean {
  const size = one.diameterInches;
  const about = plain(`${nameOf(one)} ${CYMBAL_TYPES[one.type]} ${one.type}`).replace(
    /hi[\s_-]*hats?\b/g,
    'hihat',
  );
  const numbers = new Set([...(about.match(/\d+([.,]\d+)?/g) ?? []), `${size}`]);
  return (word) => {
    // 20 means the size, or a number in the name, but not the beginning of 2002.
    if (/^\d+([.,]\d+)?$/.test(word)) {
      return numbers.has(word) || numbers.has(word.replace(',', '.'));
    }
    return (
      about.includes(word) ||
      (word.length > 3 && /s$/.test(word) && about.includes(word.replace(/e?s$/, '')))
    );
  };
}

const among = <T>(wanted: readonly T[], value: T | null) =>
  !wanted.length || (value !== null && wanted.includes(value));

function within(one: Exhibit, price: NonNullable<Wishes['price']>): boolean {
  return (
    one.price?.currency === price.currency &&
    one.price.amount >= (price.min ?? 0) &&
    one.price.amount <= (price.max ?? Infinity)
  );
}

export function matching(all: readonly Exhibit[], wishes: Wishes): Exhibit[] {
  const words = wordsOf(wishes.text);
  return all.filter(
    (one) =>
      among(wishes.brands, one.manufacturer) &&
      among(wishes.sizes, one.diameterInches) &&
      among(wishes.types, one.type) &&
      among(wishes.grades, one.grade) &&
      among(wishes.availabilities, one.availability) &&
      (!wishes.price || within(one, wishes.price)) &&
      words.every(mentions(one)),
  );
}

export const without = (wishes: Wishes, facet: Facet): Wishes => ({
  ...wishes,
  [facet]: NOTHING[facet],
});

export const byName = (a: Exhibit, b: Exhibit) =>
  nameOf(a).localeCompare(nameOf(b), language()) || a.id.localeCompare(b.id);

export function sorted(found: readonly Exhibit[], order: Order): Exhibit[] {
  const status = Object.keys(AVAILABILITIES);
  const rank = (one: Exhibit) => status.indexOf(one.availability);
  /** Without a price last. Different currencies stay apart, as they can't be compared. */
  const byPrice = (way: 1 | -1) => (a: Exhibit, b: Exhibit) => {
    if (!a.price || !b.price) {
      return +!a.price - +!b.price;
    }
    return (
      a.price.currency.localeCompare(b.price.currency) || way * (a.price.amount - b.price.amount)
    );
  };
  const compare: Record<Order, (a: Exhibit, b: Exhibit) => number> = {
    NEWEST: (a, b) => (a.recency ?? 0) - (b.recency ?? 0),
    NAME: () => 0,
    AVAILABLE: (a, b) => rank(a) - rank(b),
    CHEAPEST: byPrice(1),
    DEAREST: byPrice(-1),
    SMALLEST: (a, b) => a.diameterInches - b.diameterInches,
    LARGEST: (a, b) => b.diameterInches - a.diameterInches,
  };
  return [...found].sort((a, b) => compare[order](a, b) || byName(a, b));
}

// --- What can be chosen -----------------------------------------------------------------------

export interface Choice<T> {
  value: T;
  count: number;
  chosen: boolean;
}

/**
 * The values that would find something together with all other wishes, and how much. What is chosen
 * stays, so that it can be taken back.
 */
export function choicesOf<T extends string | number>(
  all: readonly Exhibit[],
  wishes: Wishes,
  facet: 'brands' | 'sizes' | 'types' | 'grades' | 'availabilities',
  value: (one: Exhibit) => T | null,
  compare: (a: T, b: T) => number,
): Choice<T>[] {
  const chosen = wishes[facet] as unknown as readonly T[];
  const counts = new Map<T, number>(chosen.map((each) => [each, 0]));
  for (const one of matching(all, without(wishes, facet))) {
    const its = value(one);
    if (its !== null) {
      counts.set(its, (counts.get(its) ?? 0) + 1);
    }
  }
  return [...counts]
    .map(([its, count]) => ({ value: its, count, chosen: chosen.includes(its) }))
    .sort((a, b) => compare(a.value, b.value));
}

/** The currencies of all prices, the most frequent first. */
export function currenciesOf(all: readonly Exhibit[]): string[] {
  const counts = new Map<string, number>();
  for (const { price } of all) {
    if (price) {
      counts.set(price.currency, (counts.get(price.currency) ?? 0) + 1);
    }
  }
  return [...counts].sort((a, b) => b[1] - a[1] || a[0].localeCompare(b[0])).map(([code]) => code);
}

export interface PriceRange {
  min: number | null;
  max: number | null;
}

/** Up to three ranges with round limits, made from the real prices. None when there are only few. */
export function priceRanges(all: readonly Exhibit[], currency: string): PriceRange[] {
  const amounts = all
    .flatMap(({ price }) => (price?.currency === currency ? [price.amount] : []))
    .sort((a, b) => a - b);
  if (amounts.length < 4) {
    return [];
  }
  const round = (exact: number) => {
    const step = 10 ** Math.floor(Math.log10(Math.max(exact, 1))) / 2;
    return Math.round(exact / step) * step;
  };
  const limits = [
    ...new Set([1, 2].map((third) => round(amounts[Math.floor((amounts.length * third) / 3)]))),
  ].filter((limit) => limit > amounts[0] && limit < amounts[amounts.length - 1]);
  return limits.length ? [null, ...limits].map((min, i) => ({ min, max: limits[i] ?? null })) : [];
}

/**
 * What stays while a visitor walks around: the last view of the catalog, so that a cymbal's page can
 * lead back to exactly that, and the cases that are open already.
 */
@Injectable({ providedIn: 'root' })
export class ShowroomVisit {
  readonly catalog = signal<Params>({});
  /** The display cases, counted from 0. */
  readonly opened = signal<ReadonlySet<number>>(new Set());

  open(...boxes: number[]): void {
    this.opened.update((before) =>
      boxes.every((each) => before.has(each)) ? before : new Set([...before, ...boxes]),
    );
  }
}
