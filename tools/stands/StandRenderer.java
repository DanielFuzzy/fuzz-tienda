import java.awt.image.BufferedImage;
import java.io.File;
import java.util.List;
import java.util.stream.IntStream;
import javax.imageio.ImageIO;

/**
 * Draws the cymbal stands that photoshoots put behind real cymbals, as pictures with a transparent
 * ground. Everything is computed from the shapes below: no photo, no model and no brand is behind
 * it. Run it from the root of the repository after a change:
 *
 * <pre>java tools/stands/StandRenderer.java backend/src/main/resources/studio</pre>
 *
 * One unit is an inch. x goes right, y goes down, z comes towards the viewer. The middle of the
 * cymbal is at zero, and everything stands behind it. Keep the constants in step with Stand.java.
 */
public class StandRenderer {

  static final int PER_INCH = 60;
  static final int WIDTH = 24 * PER_INCH;
  static final int HEIGHT = 34 * PER_INCH;
  static final double MIDDLE_X = 6;
  static final double MIDDLE_Y = 2;
  static final int SAMPLES = 3;

  record V(double x, double y, double z) {
    V plus(V o, double k) {
      return new V(x + o.x * k, y + o.y * k, z + o.z * k);
    }

    V minus(V o) {
      return new V(x - o.x, y - o.y, z - o.z);
    }

    double dot(V o) {
      return x * o.x + y * o.y + z * o.z;
    }

    double length() {
      return Math.sqrt(dot(this));
    }

    V unit() {
      return new V(0, 0, 0).plus(this, 1 / length());
    }
  }

  enum Material {
    CHROME,
    RUBBER
  }

  interface Shape {
    double distance(V p);
  }

  record Part(Shape shape, Material material) {}

  /** A round bar with slightly rounded ends. */
  static Part bar(Material material, V a, V b, double radius) {
    V axis = b.minus(a);
    double length = axis.length();
    V along = axis.unit();
    double rounding = Math.min(0.08, radius / 2);
    return new Part(
        p -> {
          V from = p.minus(a);
          double height = from.dot(along);
          double side = from.plus(along, -height).length() - radius + rounding;
          double end = Math.abs(height - length / 2) - length / 2 + rounding;
          return Math.min(Math.max(side, end), 0)
              + Math.hypot(Math.max(side, 0), Math.max(end, 0))
              - rounding;
        },
        material);
  }

  static Part tube(double y0, double y1, double radius, double x, double z) {
    return bar(Material.CHROME, new V(x, y0, z), new V(x, y1, z), radius);
  }

  /** Two flat wings on a bolt, seen from the front. */
  static Part wing(V at, double turn) {
    double cos = Math.cos(turn);
    double sin = Math.sin(turn);
    return new Part(
        p -> {
          V q = p.minus(at);
          double x = q.x * cos + q.y * sin;
          double y = -q.x * sin + q.y * cos;
          double wings =
              new V((Math.abs(x) - 0.62) / 0.55, (y + 0.1 * Math.abs(x)) / 0.3, q.z / 0.14)
                          .length()
                      * 0.14
                  - 0.14;
          double bolt = new V(x, y, q.z * 0.6).length() - 0.27;
          return Math.min(wings, bolt);
        },
        Material.CHROME);
  }

  static List<Part> straight() {
    return List.of(
        tube(0.5, 14, 0.3, 0, -2),
        tube(13.2, 14.9, 0.62, 0, -2),
        bar(Material.RUBBER, new V(0, 13.0, -2), new V(0, 13.3, -2), 0.5),
        wing(new V(0.95, 14.05, -1.4), 0.5),
        tube(14.5, 24, 0.44, 0, -2),
        tube(22.8, 24.6, 0.76, 0, -2),
        wing(new V(-1.05, 23.7, -1.3), -0.4),
        tube(24, 40, 0.56, 0, -2));
  }

  static List<Part> boom() {
    V joint = new V(9.3, 10.4, -4.4);
    return List.of(
        bar(Material.CHROME, new V(0, 0, -2.4), new V(11.9, 13.3, -5), 0.29),
        bar(Material.RUBBER, new V(11.7, 13.08, -4.95), new V(12.3, 13.75, -5.1), 0.38),
        bar(Material.CHROME, joint.plus(new V(0, 0, 1), -1.1), joint.plus(new V(0, 0, 1), 1.0), 0.86),
        bar(Material.RUBBER, joint.plus(new V(0, 0, 1), 0.9), joint.plus(new V(0, 0, 1), 1.12), 0.7),
        wing(joint.plus(new V(0, 0, 1), 1.5), 0.75),
        tube(11.0, 20, 0.38, 9.3, -4.6),
        tube(19.2, 21.0, 0.7, 9.3, -4.6),
        bar(Material.RUBBER, new V(9.3, 19.0, -4.6), new V(9.3, 19.3, -4.6), 0.56),
        wing(new V(10.35, 20.1, -3.9), 0.45),
        tube(20, 40, 0.52, 9.3, -4.6));
  }

  static List<Part> hiHat() {
    return List.of(
        tube(-1, 12, 0.14, 0, -2),
        tube(2, 15, 0.4, 0, -2),
        tube(9.6, 10.8, 0.62, 0, -2),
        tube(14.2, 16.0, 0.74, 0, -2),
        bar(Material.RUBBER, new V(0, 14.0, -2), new V(0, 14.3, -2), 0.6),
        wing(new V(1.05, 15.1, -1.3), 0.35),
        tube(15, 40, 0.55, 0, -2));
  }

  public static void main(String[] arguments) throws Exception {
    File folder = new File(arguments[0]);
    draw(straight(), new File(folder, "stand-straight.png"));
    draw(boom(), new File(folder, "stand-boom.png"));
    draw(hiHat(), new File(folder, "stand-hi-hat.png"));
  }

  static void draw(List<Part> parts, File file) throws Exception {
    BufferedImage image = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_ARGB);
    IntStream.range(0, HEIGHT)
        .parallel()
        .forEach(y -> {
          int[] row = new int[WIDTH];
          for (int x = 0; x < WIDTH; x++) {
            row[x] = pixel(parts, x, y);
          }
          synchronized (image) {
            image.setRGB(0, y, WIDTH, 1, row, 0, WIDTH);
          }
        });
    ImageIO.write(image, "png", file);
  }

  static int pixel(List<Part> parts, int column, int line) {
    double[] sum = new double[4];
    for (int k = 0; k < SAMPLES * SAMPLES; k++) {
      double x = (column + (k % SAMPLES + 0.5) / SAMPLES) / PER_INCH - MIDDLE_X;
      double y = (line + (k / SAMPLES + 0.5) / SAMPLES) / PER_INCH - MIDDLE_Y;
      double[] seen = look(parts, new V(x, y, 4));
      if (seen != null) {
        for (int c = 0; c < 3; c++) {
          sum[c] += seen[c];
        }
        sum[3]++;
      }
    }
    if (sum[3] == 0) {
      return 0;
    }
    int argb = (int) Math.round(255 * sum[3] / (SAMPLES * SAMPLES)) << 24;
    for (int c = 0; c < 3; c++) {
      double value = Math.pow(Math.clamp(sum[c] / sum[3], 0, 1), 1 / 2.2);
      argb |= (int) Math.round(255 * value) << (16 - 8 * c);
    }
    return argb;
  }

  /** From far away, so that every inch is as large as any other. */
  static double[] look(List<Part> parts, V from) {
    V ahead = new V(0, 0, -1);
    double way = 0;
    while (way < 12) {
      V p = from.plus(ahead, way);
      double distance = nearest(parts, p);
      if (distance < 0.0015) {
        return light(parts, p, ahead);
      }
      way += distance * 0.8;
    }
    return null;
  }

  static double nearest(List<Part> parts, V p) {
    double least = Double.MAX_VALUE;
    for (Part part : parts) {
      least = Math.min(least, part.shape().distance(p));
    }
    return least;
  }

  static double[] light(List<Part> parts, V p, V ahead) {
    double e = 0.002;
    V normal =
        new V(
                nearest(parts, new V(p.x + e, p.y, p.z)) - nearest(parts, new V(p.x - e, p.y, p.z)),
                nearest(parts, new V(p.x, p.y + e, p.z)) - nearest(parts, new V(p.x, p.y - e, p.z)),
                nearest(parts, new V(p.x, p.y, p.z + e)) - nearest(parts, new V(p.x, p.y, p.z - e)))
            .unit();
    Part hit = parts.getFirst();
    for (Part part : parts) {
      if (part.shape().distance(p) < hit.shape().distance(p)) {
        hit = part;
      }
    }
    // Where parts meet, less light arrives.
    double open = 1;
    for (int i = 1; i <= 4; i++) {
      double reach = 0.12 * i;
      open -= 0.35 / i * Math.max(0, reach - nearest(parts, p.plus(normal, reach))) / reach;
    }
    open = Math.clamp(open, 0.15, 1);
    double facing = -normal.dot(ahead);
    V mirrored = ahead.plus(normal, 2 * facing);
    double edge = Math.pow(1 - Math.max(facing, 0), 5);
    double[] room = room(mirrored, normal);
    double[] result = new double[3];
    for (int c = 0; c < 3; c++) {
      result[c] =
          hit.material() == Material.CHROME
              ? open * room[c] * (0.62 + 0.3 * edge)
              : open * (0.012 + 0.03 * room[c] * (0.4 + edge));
    }
    return result;
  }

  /** What the metal mirrors: a dark studio with a large soft light on the left and a strip right. */
  static double[] room(V direction, V normal) {
    double side = direction.x;
    double up = -direction.y;
    double soft = box(side, -0.82, 0.17) * (0.65 + 0.35 * box(up, 0.25, 0.8));
    double strip = 0.75 * box(side, 0.72, 0.06);
    double rim = 0.35 * box(side, 0.97, 0.05);
    double above = 0.55 * box(up, 0.85, 0.2);
    double front = 0.16 * Math.exp(-6 * side * side);
    double base = 0.035 + 0.05 * Math.max(0, up) + 0.02 * Math.max(0, normal.z);
    double floor = direction.y > 0.3 ? 0.05 * (direction.y - 0.3) : 0;
    double all = base + soft + strip + above + front + floor;
    return new double[] {all * 1.0 + rim * 0.8, all * 0.985 + rim * 0.75, all * 0.97 + rim};
  }

  /** One inside a band around the middle, and soft towards its borders. */
  static double box(double value, double middle, double half) {
    double t = Math.clamp((half * 1.6 - Math.abs(value - middle)) / (half * 0.9), 0, 1);
    return t * t * (3 - 2 * t);
  }
}
