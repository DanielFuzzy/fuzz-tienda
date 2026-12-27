import { Exhibit, inches } from './showroom.api';
import { byName } from './wishes';

/** One padded column of a display case. */
export interface Section {
  exhibits: Exhibit[];
  /** The sizes in it: "16″", or "10″ – 12″". */
  label: string;
}

/** Eight columns each, from left to right. Null is an empty column. */
export type DisplayCase = (Section | null)[];

const COLUMNS = 8;
const CASES = 2;
/** With more in a column, single cymbals are hard to tell apart. */
const COMFORTABLE = 8;

const sizeOf = (group: Exhibit[]) => group[0].diameterInches;

export function sizesOf(exhibits: readonly Exhibit[]): string {
  const sizes = exhibits.map((each) => each.diameterInches);
  const [from, to] = [Math.min(...sizes), Math.max(...sizes)];
  return from === to ? inches(from) : `${inches(from)} – ${inches(to)}`;
}

/**
 * Sets the collection up in two display cases, like a shop would: by size, and within a size by
 * brand. It is made only from what is public. The server never tells where a cymbal is really kept,
 * so this can't give it away. The same collection always gives the same arrangement.
 */
export function arrange(all: readonly Exhibit[]): DisplayCase[] {
  const inOrder = [...all].sort((a, b) => a.diameterInches - b.diameterInches || byName(a, b));
  const groups: Exhibit[][] = [];
  for (const one of inOrder) {
    const last = groups.at(-1);
    if (last && sizeOf(last) === one.diameterInches) {
      last.push(one);
    } else {
      groups.push([one]);
    }
  }
  while (groups.length > COLUMNS * CASES) {
    mergeSmallestNeighbours(groups);
  }
  while (groups.length < COLUMNS * CASES) {
    const largest = groups.reduce((a, b, i) => (b.length > (groups[a]?.length ?? 0) ? i : a), 0);
    if ((groups[largest]?.length ?? 0) <= COMFORTABLE) {
      break;
    }
    groups.splice(largest, 1, ...halves(groups[largest]));
  }
  const first = Math.ceil(groups.length / CASES);
  return [groups.slice(0, first), groups.slice(first)].map(inTheMiddle);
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

/** Between two brands if possible, as near to the middle as it gets. */
function halves(group: Exhibit[]): [Exhibit[], Exhibit[]] {
  const middle = group.length / 2;
  const borders = group
    .map((one, i) => (i && one.manufacturer !== group[i - 1].manufacturer ? i : 0))
    .filter((i) => i >= group.length / 4 && i <= (group.length * 3) / 4)
    .sort((a, b) => Math.abs(a - middle) - Math.abs(b - middle));
  const cut = borders.at(0) ?? Math.ceil(middle);
  return [group.slice(0, cut), group.slice(cut)];
}

function inTheMiddle(groups: Exhibit[][]): DisplayCase {
  const left = Math.floor((COLUMNS - groups.length) / 2);
  return Array.from({ length: COLUMNS }, (_, i) => {
    const exhibits = groups[i - left];
    return exhibits ? { exhibits, label: sizesOf(exhibits) } : null;
  });
}
