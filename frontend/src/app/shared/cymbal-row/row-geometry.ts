/**
 * Where the cymbals of a column are when somebody looks into it from above its front. Heights are
 * percentages of the height of the picture. Diameters are to scale among each other; the distances
 * between the cymbals are only there to tell them apart.
 */
export interface Standing {
  /** The middle of the cymbal, from the top of the picture. */
  y: number;
  /** Its diameter. */
  size: number;
  /** In degrees. A cymbal that stands behind is seen a little from above. */
  lean: number;
  /** 1 for the chosen one, less for those further back. */
  light: number;
  /** The nearest are drawn over the others. */
  layer: number;
  visible: boolean;
  /** From 0 to 1. Only on the way between two places it is anything else. */
  shown: number;
}

const LARGEST_INCHES = 24;
const LARGEST_SIZE = 76;
/** The largest cymbal is never wider than this share of the width of the picture. */
const WIDEST = 0.9;
/** What is left below the chosen one, so that its rim is never cut off. */
const BOTTOM = 4;
/** More of them would leave each only a few pixels. The rail reaches the others. */
export const VISIBLE_BEHIND = 8;
const LEAN = 34;
const TOP = 5;
const SMALLER_PER_STEP = 0.055;

/**
 * `shape` is the height of the picture divided by its width. In a tall picture the cymbals are
 * smaller shares of its height, so that they still fit across it, and more of the row behind shows.
 */
export function standInRow(inches: readonly number[], current: number, shape = 1): Standing[] {
  const largest = Math.min(LARGEST_SIZE, (WIDEST * 100) / Math.max(shape, 0.01));
  const sizeOf = (diameter: number) =>
    (Math.min(diameter, LARGEST_INCHES) / LARGEST_INCHES) * largest;
  const behind = Math.min(VISIBLE_BEHIND, Math.max(0, inches.length - 1 - current));
  const chosenSize = sizeOf(inches[current] ?? LARGEST_INCHES);
  // The more stand behind it, the lower the chosen one, so that something of each can be seen.
  // But never so low that its lower rim leaves the picture.
  const middle = Math.min(52 + Math.min(behind, 5) * 4, 100 - BOTTOM - chosenSize / 2);
  const chosenTop = middle - chosenSize / 2;
  const strip = Math.min(13, (chosenTop - TOP) / Math.max(1, behind));

  return inches.map((diameter, index) => {
    const steps = index - current;
    const layer = inches.length - Math.abs(steps);
    const size = sizeOf(diameter) * (1 - SMALLER_PER_STEP * Math.max(0, Math.min(steps, 9)));
    if (steps < 0) {
      // Already looked at: tipped towards the viewer, out of the picture.
      return { y: 150, size, lean: -60, light: 1, layer, visible: false, shown: 0 };
    }
    if (steps === 0) {
      return { y: middle, size, lean: 0, light: 1, layer, visible: true, shown: 1 };
    }
    const seen = size * Math.cos((LEAN * Math.PI) / 180);
    const place = Math.min(steps, VISIBLE_BEHIND);
    return {
      y: chosenTop - strip * place + seen / 2,
      size,
      lean: LEAN,
      light: Math.max(0.35, 0.9 - 0.09 * place),
      layer,
      visible: steps <= VISIBLE_BEHIND,
      shown: steps <= VISIBLE_BEHIND ? 1 : 0,
    };
  });
}

/** The same while a finger moves the row: 1.5 is halfway from the second cymbal to the third. */
export function standBetween(inches: readonly number[], position: number, shape = 1): Standing[] {
  const from = Math.floor(position);
  const way = position - from;
  const before = standInRow(inches, from, shape);
  if (!way) {
    return before;
  }
  const after = standInRow(inches, from + 1, shape);
  const between = (a: number, b: number) => a + (b - a) * way;
  return before.map((a, index) => {
    const b = after[index];
    return {
      y: between(a.y, b.y),
      size: between(a.size, b.size),
      lean: between(a.lean, b.lean),
      light: between(a.light, b.light),
      // The one that leaves stays in front of the others until it is gone.
      layer: a.layer,
      visible: a.visible || b.visible,
      // It leaves through the lower edge, so it only fades at the end.
      shown: index === from ? 1 - way ** 4 : between(a.shown, b.shown),
    };
  });
}
