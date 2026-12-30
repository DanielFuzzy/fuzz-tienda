import { Lie, hinge, pivot, toCymbal, toPicture } from './lie';

const turned: Lie = {
  x: 0.1,
  y: 0.1,
  width: 0.8,
  height: 0.5,
  rim: {
    x: 0.5,
    y: 0.35,
    diameter: 0.8,
    roundness: 0.6,
    towards: 110,
    holeX: 0.47,
    holeY: 0.3,
    held: true,
  },
};
const straight: Lie = { x: 0.1, y: 0.2, width: 0.8, height: 0.64, rim: null };

describe('how a cymbal lies in its picture', () => {
  it('puts the middle at the mounting hole and the rim on the ellipse', () => {
    const middle = toPicture(turned, { x: 0.5, y: 0.5 });
    expect(middle.x).toBeCloseTo(0.47);
    expect(middle.y).toBeCloseTo(0.3);
    const { rim } = turned;
    const angle = (rim!.towards * Math.PI) / 180;
    for (let k = 0; k < 12; k++) {
      const at = toPicture(turned, {
        x: 0.5 + 0.5 * Math.cos((k * Math.PI) / 6),
        y: 0.5 + 0.5 * Math.sin((k * Math.PI) / 6),
      });
      const [x, y] = [at.x - rim!.x, 1.25 * (at.y - rim!.y)];
      const short = x * Math.cos(angle) - y * Math.sin(angle);
      const long = x * Math.sin(angle) + y * Math.cos(angle);
      expect(Math.hypot(long / 0.4, short / 0.24)).toBeCloseTo(1);
    }
  });

  it('finds the same point again after dragging', () => {
    for (const lie of [turned, straight]) {
      for (const point of [
        { x: 0.5, y: 0.43 },
        { x: 0.82, y: 0.7 },
        { x: 0.2, y: 0.35 },
      ]) {
        const back = toCymbal(lie, toPicture(lie, point));
        expect(back.x).toBeCloseTo(point.x, 4);
        expect(back.y).toBeCloseTo(point.y, 4);
      }
    }
  });

  it('rocks in the plane of the cymbal, down where it was hit', () => {
    expect(pivot(turned).x).toBeCloseTo(0.4625);
    const right = hinge(straight, { x: 0.9, y: 0.5 });
    // Turned like this by CSS, the right side goes away from the viewer.
    expect(right[0]).toBeCloseTo(0);
    expect(right[1]).toBeCloseTo(1);
    const [x, y, z] = hinge(turned, { x: 0.82, y: 0.7 });
    const angle = (110 * Math.PI) / 180;
    expect(0.8 * Math.cos(angle) * x - 0.8 * Math.sin(angle) * y + 0.6 * z).toBeCloseTo(0);
  });
});
