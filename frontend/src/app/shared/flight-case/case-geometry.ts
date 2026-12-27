/**
 * Where things are in the picture of the open flight case (public/case/empty.webp). All numbers are
 * points of that picture. They are not measurements of the case.
 */
export const PICTURE = { width: 990, height: 560 };

/** The inside of every column at its back edge and at its front edge: left, right. */
const COLUMNS: readonly (readonly [number, number, number, number])[] = [
  [98.7, 194, 42.7, 146.7],
  [204, 290.7, 162, 260.7],
  [302.7, 389.3, 276.7, 376.7],
  [400.7, 488.3, 390.7, 487.3],
  [499, 588.7, 500.7, 612],
  [600, 686.7, 626.7, 725.3],
  [698.7, 785.3, 742.3, 840],
  [796, 879.3, 856.7, 954],
];
const BACK = 228.7;
const FRONT = 453;
/** The padded front edge hides everything below. */
const PAD = 427;
const FLOOR = 455;
const LARGEST_INCHES = 24;
const LARGEST_RADIUS = 112;
/** How wide a cymbal looks for its height. The further from the middle, the more of it is seen. */
const WIDTHS = [0.08, 0.15, 0.23, 0.31];

const between = (from: number, to: number, share: number) => from + (to - from) * share;

export interface ColumnShape {
  number: number;
  /** The outline of the whole column. */
  outline: string;
  /** The part in which cymbals can be seen. */
  opening: string;
  label: readonly [number, number];
}

function shape(
  [backLeft, backRight, frontLeft, frontRight]: (typeof COLUMNS)[number],
  end: number,
) {
  const depth = (end - BACK) / (FRONT - BACK);
  const left = between(backLeft, frontLeft, depth).toFixed(1);
  const right = between(backRight, frontRight, depth).toFixed(1);
  return `M${backLeft} ${BACK}H${backRight}L${right} ${end}H${left}Z`;
}

export const COLUMN_SHAPES: readonly ColumnShape[] = COLUMNS.map((column, i) => ({
  number: i + 1,
  outline: shape(column, FRONT),
  opening: shape(column, PAD),
  label: [between(column[2], column[3], 0.5), 440],
}));

/** Moves the case so that the given column fills the view, as if one bent over it. */
export function closeUpOf(column: number): string {
  const [backLeft, backRight, frontLeft, frontRight] = COLUMNS[column - 1];
  const x = (backLeft + backRight + frontLeft + frontRight) / 4 / PICTURE.width;
  const y = (BACK + FRONT) / 2 / PICTURE.height;
  const shift = (share: number) => `${((0.5 - share) * CLOSER * 100).toFixed(1)}%`;
  return `translate(${shift(x)}, ${shift(y)}) scale(${CLOSER})`;
}
const CLOSER = 4;

/** A cymbal standing on its edge. */
export interface StandingShape {
  x: number;
  y: number;
  rx: number;
  ry: number;
  /** In degrees, because the columns run towards the middle of the picture. */
  tilt: number;
  /** Which of the four views of a cymbal fits: 0 almost from the edge, 3 mostly from the side. */
  view: number;
  /** Right of the middle, the other side is seen. */
  mirrored: boolean;
}

/**
 * Places the cymbals of a column, the first one in front. Relative diameters are to scale. The
 * distance between them is only there to tell them apart.
 */
export function standingShapes(column: number, inches: readonly number[]): StandingShape[] {
  const [backLeft, backRight, frontLeft, frontRight] = COLUMNS[column - 1];
  const mirrored = column > COLUMNS.length / 2;
  const view = mirrored ? column - 5 : 4 - column;
  const last = Math.max(inches.length - 1, 1);
  const radius = (diameter: number) =>
    (Math.min(diameter, LARGEST_INCHES) / LARGEST_INCHES) * LARGEST_RADIUS;
  const widest = Math.max(0, ...inches.map(radius)) * WIDTHS[view];
  const room = (backRight - backLeft) * 0.92 - 2 * widest;
  const sideStep = Math.min(15, Math.max(room, 12) / last);
  const depthStep = Math.min(1.5, 10 / last);
  return inches.map((diameter, index) => {
    const ry = radius(diameter);
    const y = FLOOR - depthStep * index - ry;
    const depth = (y - BACK) / (FRONT - BACK);
    const middle =
      (between(backLeft, frontLeft, depth) + between(backRight, frontRight, depth)) / 2;
    // The one in front is the nearest to the middle of the case, where the view comes from.
    const aside = ((inches.length - 1) / 2 - index) * sideStep * (mirrored ? -1 : 1);
    return {
      x: middle + aside,
      y,
      rx: ry * WIDTHS[view],
      ry,
      tilt: (mirrored ? -1 : 1) * (view + 0.5) * 2.2,
      view,
      mirrored,
    };
  });
}

/** The pictures of a cymbal have this radius. */
const PICTURE_RADIUS = 250;
const METALS = ['gold', 'bronze', 'gold', 'dark'];

/**
 * How a cymbal is drawn. The shade of the metal only tells neighbours apart: it follows from the id,
 * so it stays the same, and says nothing about the finish of the real cymbal.
 */
export function drawing(id: string, shape: StandingShape) {
  const metal = METALS[[...id].reduce((sum, each) => sum + each.charCodeAt(0), 0) % METALS.length];
  const scale = shape.ry / PICTURE_RADIUS;
  return {
    picture: `/case/cymbal-${shape.view}-${metal}.webp`,
    width: shape.rx / scale,
    transform:
      `translate(${shape.x.toFixed(1)} ${shape.y.toFixed(1)}) rotate(${shape.tilt.toFixed(1)}) ` +
      `scale(${(shape.mirrored ? -scale : scale).toFixed(4)} ${scale.toFixed(4)})`,
  };
}

/** Something small that lies in front of the cymbals of a column. Its pictures are 100 wide. */
export function lying(column: number, x: number, size: number, angle: number): string {
  const [, , left, right] = COLUMNS[column - 1];
  const wide = SMALL * size;
  const aside = Math.min(wide / 2, (right - left) / 2);
  return (
    `translate(${between(left + aside, right - aside, x).toFixed(1)} ${(PAD - wide * 0.38).toFixed(1)}) ` +
    `scale(${(wide / 100).toFixed(3)} ${((wide / 100) * 0.75).toFixed(3)}) rotate(${angle})`
  );
}
const SMALL = 42;
