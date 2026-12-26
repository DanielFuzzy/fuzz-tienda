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
}

const LARGEST_INCHES = 24;
const LARGEST_SIZE = 76;
/** More of them would leave each only a few pixels. The rail reaches the others. */
export const VISIBLE_BEHIND = 8;
const LEAN = 34;
const TOP = 5;
const SMALLER_PER_STEP = 0.055;

export function standInRow(inches: readonly number[], current: number): Standing[] {
  const sizeOf = (diameter: number) =>
    (Math.min(diameter, LARGEST_INCHES) / LARGEST_INCHES) * LARGEST_SIZE;
  const behind = Math.min(VISIBLE_BEHIND, Math.max(0, inches.length - 1 - current));
  // The more stand behind it, the lower the chosen one, so that something of each can be seen.
  const middle = 52 + Math.min(behind, 5) * 4;
  const chosenTop = middle - sizeOf(inches[current] ?? LARGEST_INCHES) / 2;
  const strip = Math.min(13, (chosenTop - TOP) / Math.max(1, behind));

  return inches.map((diameter, index) => {
    const steps = index - current;
    const layer = inches.length - Math.abs(steps);
    const size = sizeOf(diameter) * (1 - SMALLER_PER_STEP * Math.max(0, Math.min(steps, 9)));
    if (steps < 0) {
      // Already looked at: tipped towards the viewer, out of the picture.
      return { y: 150, size, lean: -60, light: 1, layer, visible: false };
    }
    if (steps === 0) {
      return { y: middle, size, lean: 0, light: 1, layer, visible: true };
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
    };
  });
}
