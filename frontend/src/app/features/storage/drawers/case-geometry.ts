/**
 * The shape of the open flight case, seen from the front and a little from above. All numbers are
 * drawing units, chosen to look like the case. They are not measurements of it.
 */
export const COLUMNS = 8;

/** The inside of the case at its back and front edge. */
const BACK = { y: 232, left: 92, right: 908 };
const FRONT = { y: 442, left: 20, right: 980 };
/** Where the cymbals stand, from the front of a column to its back. */
const FLOOR = { front: 436, back: 352 };
const LARGEST_INCHES = 24;

type Point = readonly [number, number];

const between = (from: number, to: number, share: number) => from + (to - from) * share;

/** A point on the wall to the left of the column with this index. 0 is in front, 1 at the back. */
function wall(index: number, depth: number): Point {
  const share = index / COLUMNS;
  return [
    between(between(FRONT.left, FRONT.right, share), between(BACK.left, BACK.right, share), depth),
    between(FRONT.y, BACK.y, depth),
  ];
}

const path = (points: Point[]) =>
  `M${points.map(([x, y]) => `${x.toFixed(1)} ${y.toFixed(1)}`).join('L')}Z`;

export interface ColumnShape {
  number: number;
  /** The outline of the whole column. */
  outline: string;
  /** The padded wall on its right, except for the last one. */
  divider: string | null;
  label: Point;
}

export const COLUMN_SHAPES: readonly ColumnShape[] = Array.from({ length: COLUMNS }, (_, i) => {
  const [backX, backY] = wall(i + 1, 1);
  const [frontX, frontY] = wall(i + 1, 0);
  return {
    number: i + 1,
    outline: path([wall(i, 1), wall(i + 1, 1), wall(i + 1, 0), wall(i, 0)]),
    divider:
      i === COLUMNS - 1
        ? null
        : path([
            [backX - 4, backY],
            [backX + 4, backY],
            [frontX + 8, frontY],
            [frontX - 8, frontY],
          ]),
    label: [(wall(i, 0)[0] + wall(i + 1, 0)[0]) / 2, 459],
  };
});

/** A cymbal standing on its edge. */
export interface StandingShape {
  x: number;
  y: number;
  rx: number;
  ry: number;
  /** In degrees, because the columns run towards the middle of the picture. */
  tilt: number;
}

/**
 * Places the cymbals of a column, the first one in front. Relative diameters are to scale. The
 * distance between them is only there to tell them apart.
 */
export function standingShapes(column: number, inches: readonly number[]): StandingShape[] {
  const last = Math.max(inches.length - 1, 1);
  const depthStep = Math.min(0.17, 0.75 / last);
  const sideStep = Math.min(8, 34 / last);
  return inches.map((diameter, index) => {
    const depth = 0.08 + depthStep * index;
    const middle = (wall(column - 1, depth)[0] + wall(column, depth)[0]) / 2;
    const aside = (middle - 500) / 500;
    const ry = (Math.min(diameter, LARGEST_INCHES) / LARGEST_INCHES) * 104 * (1 - 0.18 * depth);
    // Those further back show on the side of the middle, where the view goes.
    const spread = (index - (inches.length - 1) / 2) * sideStep * (aside < 0 ? 1 : -1);
    return {
      x: middle + spread,
      y: between(FLOOR.front, FLOOR.back, depth) - ry,
      rx: ry * (0.11 + 0.12 * Math.abs(aside)),
      ry,
      tilt: -7 * aside,
    };
  });
}
