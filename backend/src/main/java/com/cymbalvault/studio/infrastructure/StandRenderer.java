package com.cymbalvault.studio.infrastructure;

import com.cymbalvault.studio.domain.Pose;
import com.cymbalvault.studio.domain.Stand;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

/**
 * Draws what holds a cymbal, at the angle from which that cymbal was photographed. Everything is
 * computed from the shapes below: no photo, no model and no brand is behind it.
 *
 * <p>One unit is an inch. x goes right, y goes up, z comes towards the camera. The mounting hole is
 * at zero.
 */
final class StandRenderer {

  /** Raise it when the shapes or the light change. */
  static final int VERSION = 2;

  private static final int SAMPLES = 3;
  private static final double FROM_ABOVE = 0.86;
  private static final double EVEN = 0.06;
  private static final double CAMERA = 46;
  private static final double FAR = 60;

  /** Red, green and blue from 0 to 255, already multiplied by the opacity from 0 to 1. */
  record Layer(float[][] ink, float[] opacity) {}

  /**
   * @param behind everything below the cymbal
   * @param before what sticks out of its hole: post, felt and wing nut
   */
  record Layers(Layer behind, Layer before) {}

  /**
   * Where to draw.
   *
   * @param holeX where the hole is in the picture, in pixels
   * @param perInch pixels of an inch
   */
  record View(int width, int height, double holeX, double holeY, double perInch) {}

  /** What metal mirrors: a very small picture of the room, and a large soft lamp on one side. */
  record Room(float[][] colours, int width, int height, int lampSide) {}

  private record V(double x, double y, double z) {
    V plus(V o, double k) {
      return new V(x + o.x * k, y + o.y * k, z + o.z * k);
    }

    double dot(V o) {
      return x * o.x + y * o.y + z * o.z;
    }

    V cross(V o) {
      return new V(y * o.z - z * o.y, z * o.x - x * o.z, x * o.y - y * o.x);
    }

    V unit() {
      double length = Math.sqrt(dot(this));
      return new V(x / length, y / length, z / length);
    }
  }

  private enum Material {
    CHROME,
    BRUSHED,
    RUBBER,
    FELT
  }

  private interface Shape {
    double distance(V p);
  }

  /** The ball around it saves most of the work. */
  private record Part(Shape shape, Material material, V middle, double reach) {}

  private final List<Part> parts = new ArrayList<>();
  private final V axis;
  private final V side;
  private final V up;
  private final Room room;

  private StandRenderer(Pose pose, Room room, boolean upright) {
    this.room = room;
    double[] normal = pose.axis();
    axis = new V(normal[0], normal[1], normal[2]);
    double down = Math.toRadians(Pose.CAMERA_DOWN);
    // Hi-hats lie flat on their stand, so there the camera must have looked down on both.
    up = upright ? axis : new V(0, Math.cos(down), Math.sin(down));
    V any = Math.abs(axis.x) < 0.9 ? new V(1, 0, 0) : new V(0, 1, 0);
    side = any.plus(axis, -any.dot(axis)).unit();
  }

  static Layers draw(Stand stand, Pose pose, View view, Room room) {
    StandRenderer below = new StandRenderer(pose, room, stand == Stand.HI_HAT);
    below.support(stand);
    StandRenderer above = new StandRenderer(pose, room, stand == Stand.HI_HAT);
    above.top(stand);
    return new Layers(below.layer(view), above.layer(view));
  }

  private V along(double height) {
    return new V(0, 0, 0).plus(axis, height);
  }

  /** What can be seen above the bell, in the order it is put on. */
  private void top(Stand stand) {
    bar(Material.FELT, along(-0.02), along(0.34), 0.62, 0.12);
    if (stand == Stand.HI_HAT) {
      bar(Material.BRUSHED, along(0.34), along(0.44), 0.5, 0.03);
      bar(Material.CHROME, along(0.44), along(1.5), 0.3, 0.05);
      bar(Material.CHROME, along(1.5), along(1.85), 0.42, 0.06);
      wing(along(1.68).plus(side, 0.5), 0.55);
      bar(Material.CHROME, along(1.8), along(5.2), 0.115, 0.05);
    } else {
      bar(Material.BRUSHED, along(0.34), along(0.42), 0.46, 0.03);
      bar(Material.CHROME, along(0.42), along(0.86), 0.25, 0.06);
      wing(along(0.86), 1);
      bar(Material.CHROME, along(0.8), along(1.42), 0.125, 0.04);
    }
  }

  private void support(Stand stand) {
    bar(Material.FELT, along(-0.6), along(-0.1), 0.62, 0.1);
    bar(Material.CHROME, along(-0.85), along(-0.6), 0.6, 0.06);
    bar(Material.CHROME, along(-2.1), along(-0.8), 0.24, 0.04);
    if (stand == Stand.HI_HAT) {
      V top = along(-1.2);
      if (axis.z > FROM_ABOVE) {
        // The rest is hidden below, and its far end must not peep out as if it hung in the air.
        bar(Material.CHROME, top.plus(up, -3), top, 0.14, 0.04);
        return;
      }
      bar(Material.CHROME, top.plus(up, -30), top, 0.14, 0.04);
      bar(Material.RUBBER, top.plus(up, -2.2), top.plus(up, -1.6), 0.85, 0.12);
      bar(Material.CHROME, top.plus(up, -2.5), top.plus(up, -2.2), 0.8, 0.05);
      post(top.plus(up, -2.4), 9);
      return;
    }
    // The tilter: two round plates beside each other, held by a wing nut.
    V joint = along(-2.35);
    V hinge = hinge();
    bar(Material.CHROME, joint.plus(hinge, -0.42), joint.plus(hinge, 0.42), 0.52, 0.08);
    wing(joint.plus(hinge, 0.72), hinge, 0.8);
    if (stand == Stand.STRAIGHT) {
      bar(Material.CHROME, joint.plus(up, -1.5), joint, 0.3, 0.05);
      post(joint.plus(up, -1.4), 8);
      return;
    }
    V sideways = new V(1, 0, -0.18).unit();
    V arm = sideways.plus(up, -0.72).unit();
    V clamp = joint.plus(arm, 9.6);
    bar(Material.CHROME, joint, joint.plus(arm, 14.4), 0.25, 0.05);
    bar(Material.RUBBER, joint.plus(arm, 14.2), joint.plus(arm, 14.9), 0.33, 0.1);
    V across = arm.cross(up).unit();
    V facing = across.z < 0 ? new V(0, 0, 0).plus(across, -1) : across;
    // The arm runs through the clamp, and the clamp turns on top of the post.
    bar(Material.CHROME, clamp.plus(arm, -0.62), clamp.plus(arm, 0.62), 0.46, 0.08);
    bar(Material.CHROME, clamp.plus(facing, -0.55), clamp.plus(facing, 0.75), 0.74, 0.09);
    bar(Material.RUBBER, clamp.plus(facing, 0.7), clamp.plus(facing, 0.84), 0.5, 0.05);
    wing(clamp.plus(facing, 1.12), facing, 1.05);
    bar(Material.CHROME, clamp.plus(up, -1.9), clamp.plus(up, -0.3), 0.36, 0.06);
    post(clamp.plus(up, -1.7), 7);
  }

  /** Level, and across the direction in which the cymbal is tilted. */
  private V hinge() {
    V across = axis.cross(up);
    if (across.dot(across) < 0.01) {
      return new V(1, 0, 0);
    }
    V found = across.unit();
    return found.x < 0 ? new V(0, 0, 0).plus(found, -1) : found;
  }

  /** Tubes inside each other, each held by a collar with a wing screw. */
  private void post(V top, double first) {
    V sideways = new V(1, 0, 0.35);
    V screw = sideways.plus(up, -sideways.dot(up)).unit();
    bar(Material.CHROME, top.plus(up, -first), top, 0.31, 0.05);
    collar(top.plus(up, -first), 0.5, screw);
    bar(Material.CHROME, top.plus(up, -first - 13), top.plus(up, -first - 1), 0.41, 0.05);
    collar(top.plus(up, -first - 13), 0.62, new V(0, 0, 0).plus(screw, -1));
    bar(Material.CHROME, top.plus(up, -60), top.plus(up, -first - 13), 0.53, 0.05);
  }

  private void collar(V at, double radius, V screw) {
    bar(Material.CHROME, at.plus(up, -0.9), at.plus(up, 0.35), radius, 0.1);
    bar(Material.RUBBER, at.plus(up, 0.33), at.plus(up, 0.5), radius * 0.86, 0.05);
    bar(
        Material.CHROME,
        at.plus(up, -0.3),
        at.plus(up, -0.3).plus(screw, radius + 0.42),
        0.13,
        0.03);
    wing(at.plus(up, -0.3).plus(screw, radius + 0.55), screw, 0.8);
  }

  /** A round bar with rounded ends. */
  private void bar(Material material, V a, V b, double radius, double rounding) {
    V whole = b.plus(a, -1);
    double length = Math.sqrt(whole.dot(whole));
    V direction = whole.unit();
    parts.add(
        new Part(
            p -> {
              V from = p.plus(a, -1);
              double height = from.dot(direction);
              V out = from.plus(direction, -height);
              double beside = Math.sqrt(out.dot(out)) - radius + rounding;
              double end = Math.abs(height - length / 2) - length / 2 + rounding;
              return Math.min(Math.max(beside, end), 0)
                  + Math.hypot(Math.max(beside, 0), Math.max(end, 0))
                  - rounding;
            },
            material,
            a.plus(whole, 0.5),
            length / 2 + radius));
  }

  private void wing(V at, double size) {
    wing(at, axis, size);
  }

  /** A nut with two ears that lean outwards. */
  private void wing(V at, V turns, double size) {
    V any = Math.abs(turns.z) < 0.85 ? new V(0.35, 0.1, 1) : new V(1, 0.45, 0);
    V flat = any.plus(turns, -any.dot(turns)).unit();
    V ears = Math.abs(turns.z) < 0.85 ? turns.cross(flat).unit() : flat;
    V thin = turns.cross(ears).unit();
    parts.add(
        new Part(
            p -> {
              V from = p.plus(at, -1);
              double x = Math.abs(from.dot(ears)) / size;
              double y = from.dot(turns) / size;
              double z = from.dot(thin) / size;
              double hub = Math.max(Math.hypot(x, z) - 0.27, Math.abs(y) - 0.26);
              double cos = 0.8;
              double sin = 0.6;
              double a = (x - 0.5) * cos + (y - 0.3) * sin;
              double b = -(x - 0.5) * sin + (y - 0.3) * cos;
              double round = Math.hypot(a / 0.42, b / 0.27);
              double ear = Math.max((round - 1) * 0.27, Math.abs(z) - 0.085);
              // Melts into the nut, as if it was cast.
              double h = Math.clamp(0.5 + (ear - hub) / 0.24, 0, 1);
              return (ear + (hub - ear) * h - 0.12 * h * (1 - h)) * size - 0.02;
            },
            Material.CHROME,
            at,
            1.25 * size));
  }

  private Layer layer(View view) {
    int count = view.width() * view.height();
    float[][] ink = new float[3][count];
    float[] opacity = new float[count];
    IntStream.range(0, view.height())
        .parallel()
        .forEach(y -> {
          for (int x = 0; x < view.width(); x++) {
            pixel(view, x, y, ink, opacity);
          }
        });
    return new Layer(ink, opacity);
  }

  private void pixel(View view, int column, int line, float[][] ink, float[] opacity) {
    double middleX = (view.width() / 2.0 - view.holeX()) / view.perInch();
    double middleY = -(view.height() / 2.0 - view.holeY()) / view.perInch();
    V eye = new V(middleX, middleY, CAMERA);
    V aim = direction(view, eye, column + 0.5, line + 0.5);
    List<Part> near = near(eye, aim, 1.5 / view.perInch());
    if (near.isEmpty()) {
      return;
    }
    // Four rays are enough except where something begins or ends.
    double[] sum = sample(near, view, eye, column, line, 2);
    int rays = 4;
    if (sum[4] > EVEN || (sum[3] > 0 && sum[3] < 4)) {
      sum = sample(near, view, eye, column, line, SAMPLES);
      rays = SAMPLES * SAMPLES;
    }
    int i = line * view.width() + column;
    opacity[i] = (float) (sum[3] / rays);
    for (int c = 0; c < 3; c++) {
      ink[c][i] = (float) (255 * sum[c] / rays);
    }
  }

  /** Red, green and blue, how many rays hit something, and how much their green differs. */
  private double[] sample(List<Part> near, View view, V eye, int column, int line, int side) {
    double[] sum = new double[5];
    double least = 1;
    double most = 0;
    for (int k = 0; k < side * side; k++) {
      double x = column + (k % side + 0.5) / side;
      double y = line + (k / side + 0.5) / side;
      double[] seen = look(near, eye, direction(view, eye, x, y));
      if (seen != null) {
        for (int c = 0; c < 3; c++) {
          double value = Math.pow(Math.clamp(seen[c], 0, 1), 1 / 2.2);
          sum[c] += value;
          if (c == 1) {
            least = Math.min(least, value);
            most = Math.max(most, value);
          }
        }
        sum[3]++;
      }
    }
    sum[4] = most - least;
    return sum;
  }

  private static V direction(View view, V eye, double x, double y) {
    return new V(
            (x - view.holeX()) / view.perInch() - eye.x,
            -(y - view.holeY()) / view.perInch() - eye.y,
            -CAMERA)
        .unit();
  }

  private List<Part> near(V eye, V aim, double spare) {
    List<Part> found = new ArrayList<>();
    for (Part part : parts) {
      V to = part.middle().plus(eye, -1);
      V off = to.plus(aim, -to.dot(aim));
      double reach = part.reach() + spare;
      if (off.dot(off) < reach * reach) {
        found.add(part);
      }
    }
    return found;
  }

  private double[] look(List<Part> near, V eye, V aim) {
    double way = CAMERA - 14;
    while (way < CAMERA + FAR) {
      V p = eye.plus(aim, way);
      double distance = nearest(near, p);
      if (distance < 0.002) {
        return light(near, p, aim);
      }
      way += distance * 0.85;
    }
    return null;
  }

  private static double nearest(List<Part> parts, V p) {
    double least = 1e9;
    for (Part part : parts) {
      V off = p.plus(part.middle(), -1);
      double ball = Math.sqrt(off.dot(off)) - part.reach();
      least = Math.min(least, ball > 0.5 ? ball : part.shape().distance(p));
    }
    return least;
  }

  private double[] light(List<Part> near, V p, V aim) {
    double e = 0.003;
    V normal =
        new V(
                nearest(near, new V(p.x + e, p.y, p.z)) - nearest(near, new V(p.x - e, p.y, p.z)),
                nearest(near, new V(p.x, p.y + e, p.z)) - nearest(near, new V(p.x, p.y - e, p.z)),
                nearest(near, new V(p.x, p.y, p.z + e)) - nearest(near, new V(p.x, p.y, p.z - e)))
            .unit();
    Part hit = near.getFirst();
    double least = 1e9;
    for (Part part : near) {
      double distance = part.shape().distance(p);
      if (distance < least) {
        least = distance;
        hit = part;
      }
    }
    double open = 1;
    for (int i = 1; i <= 4; i++) {
      double reach = 0.14 * i;
      open -= 0.4 / i * Math.max(0, reach - nearest(parts, p.plus(normal, reach))) / reach;
    }
    // The cymbal itself is a roof over everything below it.
    double below = -p.dot(axis);
    if (below > 0.05) {
      V out = p.plus(axis, below);
      double inside = Math.clamp((8 - Math.sqrt(out.dot(out))) / 3, 0, 1);
      open *= 1 - 0.65 * inside * Math.exp(-below / 5);
    }
    open = Math.clamp(open, 0.08, 1);
    double facing = Math.max(0, -normal.dot(aim));
    V mirrored = aim.plus(normal, 2 * facing);
    double edge = Math.pow(1 - facing, 5);
    double[] seen = mirrored(mirrored);
    double[] soft = mirrored(normal);
    double[] result = new double[3];
    for (int c = 0; c < 3; c++) {
      result[c] =
          open
              * switch (hit.material()) {
                case CHROME -> seen[c] * (0.66 + 0.34 * edge);
                case BRUSHED -> 0.3 * seen[c] + 0.45 * soft[c];
                case RUBBER -> 0.02 * soft[c] + seen[c] * (0.03 + 0.25 * edge);
                case FELT -> 0.045 * soft[c] + 0.004;
              };
    }
    return result;
  }

  /** Light from this direction. Smooth, because the room is out of focus. */
  private double[] mirrored(V direction) {
    double x = Math.clamp(0.5 + 0.5 * direction.x, 0, 1) * (room.width() - 1);
    double y = Math.clamp(0.5 - 0.5 * direction.y, 0, 1) * (room.height() - 1);
    double across = direction.x * room.lampSide();
    double lamp =
        1.6 * band(across, 0.62, 0.2) * band(direction.y, 0.38, 0.42)
            + 0.8 * band(across, -0.8, 0.12) * band(direction.y, 0.2, 0.6);
    double[] result = new double[3];
    for (int c = 0; c < 3; c++) {
      double wall =
          Pixels.between(room.colours()[c], room.width(), room.height(), x, y, true) / 255;
      double warm = c == 0 ? 1 : c == 1 ? 0.95 : 0.87;
      result[c] = 0.012 + 0.95 * Math.pow(wall, 2.2) + lamp * warm;
    }
    return result;
  }

  /** One inside a band around the middle, and soft towards its borders. */
  private static double band(double value, double middle, double half) {
    double t = Math.clamp((half * 1.5 - Math.abs(value - middle)) / half, 0, 1);
    return t * t * (3 - 2 * t);
  }
}
