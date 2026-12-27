import { localNumber, t } from '../../shared/i18n/i18n';
import { formatMoney } from '../../shared/money';
import { CYMBAL_TYPES } from '../collection/collection.api';
import { AVAILABILITIES, Exhibit, inches } from './showroom.api';
import { Order, sorted } from './wishes';

/** One padded column of the display case. */
export interface Section {
  exhibits: Exhibit[];
  /** What its cymbals have in common, such as "16″" or "Zildjian". Empty when they are mixed. */
  label: string;
}

/** Eight columns, from left to right. Null is an empty column. */
export type DisplayCase = (Section | null)[];

const COLUMNS = 8;
/** With more in a column, single cymbals are hard to tell apart. */
const COMFORTABLE = 8;

/** The orders in which some cymbals belong together, so that they share a column. */
const GROUPS: Partial<Record<Order, (one: Exhibit) => string | number>> = {
  SMALLEST: (one) => one.diameterInches,
  LARGEST: (one) => one.diameterInches,
  NAME: (one) => one.manufacturer,
  TYPE: (one) => one.type,
  AVAILABLE: (one) => one.availability,
};

const unique = (names: string[]) => [...new Set(names)].join(', ');

function pricesOf(exhibits: readonly Exhibit[]): string {
  const prices = exhibits.flatMap(({ price }) => (price ? [price] : []));
  const [first, last] = [prices[0], prices[prices.length - 1]];
  if (!first) {
    return t('Ask for the price');
  }
  if (first.currency !== last.currency) {
    return `${formatMoney(first, true)} – ${formatMoney(last, true)}`;
  }
  const [from, to] = [first, last].map(({ amount }) => localNumber(Math.round(amount)));
  return `${from === to ? from : `${from} – ${to}`} ${first.currency}`;
}

function labelOf(exhibits: readonly Exhibit[], order: Order): string {
  switch (order) {
    case 'SMALLEST':
    case 'LARGEST': {
      const [from, to] = [exhibits[0], exhibits[exhibits.length - 1]].map((each) =>
        inches(each.diameterInches),
      );
      return from === to ? from : `${from} – ${to}`;
    }
    case 'NAME':
      return unique(exhibits.map((each) => each.manufacturer));
    case 'TYPE':
      return unique(exhibits.map((each) => CYMBAL_TYPES[each.type]));
    case 'AVAILABLE':
      return unique(exhibits.map((each) => AVAILABILITIES[each.availability]));
    case 'CHEAPEST':
    case 'DEAREST':
      return pricesOf(exhibits);
    default:
      return '';
  }
}

/**
 * Sets the whole collection up in the display case, in the order that the visitor chose. It is made
 * only from what is public. The server never tells where a cymbal is really kept, so this can't
 * give it away.
 */
export function arrange(all: readonly Exhibit[], order: Order, seed: number): DisplayCase {
  const inOrder = sorted(all, order, seed);
  const key = GROUPS[order];
  const groups = key ? grouped(inOrder, key) : evenly(inOrder);
  const left = Math.floor((COLUMNS - groups.length) / 2);
  return Array.from({ length: COLUMNS }, (_, i) => {
    const exhibits = groups[i - left];
    return exhibits ? { exhibits, label: labelOf(exhibits, order) } : null;
  });
}

/** Every column gets as many as the others, or one less. */
function evenly(all: Exhibit[]): Exhibit[][] {
  const columns = Math.min(COLUMNS, all.length);
  return Array.from({ length: columns }, (_, i) =>
    all.slice(Math.ceil((i * all.length) / columns), Math.ceil(((i + 1) * all.length) / columns)),
  );
}

function grouped(inOrder: Exhibit[], key: (one: Exhibit) => string | number): Exhibit[][] {
  const groups: Exhibit[][] = [];
  for (const one of inOrder) {
    const last = groups.at(-1);
    if (last && key(last[0]) === key(one)) {
      last.push(one);
    } else {
      groups.push([one]);
    }
  }
  while (groups.length > COLUMNS) {
    mergeSmallestNeighbours(groups);
  }
  while (groups.length < COLUMNS) {
    const largest = groups.reduce((a, b, i) => (b.length > (groups[a]?.length ?? 0) ? i : a), 0);
    if ((groups[largest]?.length ?? 0) <= COMFORTABLE) {
      break;
    }
    const half = Math.ceil(groups[largest].length / 2);
    groups.splice(largest, 1, groups[largest].slice(0, half), groups[largest].slice(half));
  }
  return groups;
}

function mergeSmallestNeighbours(groups: Exhibit[][]): void {
  let at = 0;
  for (let i = 1; i < groups.length - 1; i++) {
    if (groups[i].length + groups[i + 1].length < groups[at].length + groups[at + 1].length) {
      at = i;
    }
  }
  groups.splice(at, 2, [...groups[at], ...groups[at + 1]]);
}
