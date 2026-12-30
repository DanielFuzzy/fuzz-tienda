/** How a cymbal lies in a picture that is four parts wide and five parts high. */
export interface Rim {
  /** Middle of the rim, as shares of the picture. */
  x: number;
  y: number;
  /** The long axis as a share of the width. */
  diameter: number;
  /** The short axis compared to the long one. 1 is seen straight on. */
  roundness: number;
  /** Where the cymbal faces, in degrees: 90 is up, 0 is right. */
  towards: number;
  holeX: number;
  holeY: number;
  /** Whether there is a picture of what holds it from above. */
  held: boolean;
}

/** The part of the picture that the cymbal fills. */
export interface Box {
  x: number;
  y: number;
  width: number;
  height: number;
}

export interface Lie extends Box {
  /** Null when nobody measured. Then it counts as seen straight on. */
  rim: Rim | null;
}

export interface Point {
  x: number;
  y: number;
}

const TALL = 1.25;
/** The bell stands out of the plane of the rim, and the rest of the cymbal hardly does. */
const raised = (radius: number) => Math.max(0, 1 - radius) ** 1.5;

/** Lengths are in widths of the picture. */
function frame(rim: Rim) {
  const angle = (rim.towards * Math.PI) / 180;
  return {
    towards: { x: Math.cos(angle), y: -Math.sin(angle) },
    offset: { x: rim.holeX - rim.x, y: TALL * (rim.holeY - rim.y) },
  };
}

/** From a point on a cymbal seen straight on, as shares of its square, to one in the picture. */
export function toPicture(lie: Lie, point: Point): Point {
  const { rim } = lie;
  if (!rim) {
    return { x: lie.x + point.x * lie.width, y: lie.y + point.y * lie.height };
  }
  const { towards, offset } = frame(rim);
  const [across, down] = [point.x - 0.5, point.y - 0.5];
  const up = raised(2 * Math.hypot(across, down));
  const less = (1 - rim.roundness) * (across * towards.x + down * towards.y);
  return {
    x: rim.x + rim.diameter * (across - less * towards.x) + up * offset.x,
    y: rim.y + (rim.diameter * (down - less * towards.y) + up * offset.y) / TALL,
  };
}

/** The other way round. How far out the point is decides on the shift, so it is approached. */
export function toCymbal(lie: Lie, point: Point): Point {
  const { rim } = lie;
  if (!rim) {
    return { x: (point.x - lie.x) / lie.width, y: (point.y - lie.y) / lie.height };
  }
  const { towards, offset } = frame(rim);
  let [across, down] = [0, 0];
  for (let i = 0; i < 40; i++) {
    const up = raised(2 * Math.hypot(across, down));
    const x = (point.x - rim.x - up * offset.x) / rim.diameter;
    const y = (TALL * (point.y - rim.y) - up * offset.y) / rim.diameter;
    const more = (1 / rim.roundness - 1) * (x * towards.x + y * towards.y);
    across = (across + x + more * towards.x) / 2;
    down = (down + y + more * towards.y) / 2;
  }
  return { x: 0.5 + across, y: 0.5 + down };
}

/** Where it is held, as shares of its box. */
export function pivot(lie: Lie): Point {
  const { rim } = lie;
  return rim
    ? { x: (rim.holeX - lie.x) / lie.width, y: (rim.holeY - lie.y) / lie.height }
    : { x: 0.5, y: 0.5 };
}

/**
 * The line around which a cymbal rocks when it is struck, for rotate3d. It lies in the plane of the
 * cymbal, so the place that was hit goes down and its shape stays right at every angle.
 */
export function hinge(lie: Lie, point: Point): [number, number, number] {
  const angle = ((lie.rim?.towards ?? 90) * Math.PI) / 180;
  const round = Math.max(0.2, lie.rim?.roundness ?? 1);
  const flat = Math.sqrt(Math.max(0, 1 - round * round));
  const normal = [flat * Math.cos(angle), -flat * Math.sin(angle), round];
  const hit = toPicture(lie, point);
  const hold = pivot(lie);
  const x = hit.x - lie.x - hold.x * lie.width;
  const y = TALL * (hit.y - lie.y - hold.y * lie.height);
  const z = -(x * normal[0] + y * normal[1]) / normal[2];
  const line = [
    z * normal[1] - y * normal[2],
    x * normal[2] - z * normal[0],
    y * normal[0] - x * normal[1],
  ];
  const length = Math.hypot(...line) || 1;
  return line.map((each) => each / length) as [number, number, number];
}
