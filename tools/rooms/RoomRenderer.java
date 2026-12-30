import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;
import java.util.stream.IntStream;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.stream.FileImageOutputStream;

/**
 * Draws the empty rooms that photoshoots come with, by following light through the shapes below. No
 * photo, no model and no painted picture is behind them. The camera stands where a drummer looks
 * from, 14 degrees down as in Pose.java, and is focused on a cymbal that isn't there.
 *
 * <pre>java tools/rooms/RoomRenderer.java backend/src/main/resources/studio [samples]</pre>
 *
 * One unit is an inch, y goes up, and the back wall is at negative z.
 */
public class RoomRenderer {

  static final int WIDTH = 280;
  static final int HEIGHT = 350;
  static final int ENLARGED = 5;
  static final double DOWN = Math.toRadians(14);
  static final double EYE = 50;
  static final double FOCUS = 46;
  /** Half the width of the lens. Much, as only the cymbal shall be sharp. */
  static final double LENS = 0.95;
  static final double PICTURE = 24;

  interface Paint {
    double[] at(double x, double y, double z);
  }

  record Box(double[] low, double[] high, Paint paint, double[] glow, double gloss) {}

  static final List<Box> boxes = new ArrayList<>();

  static double[] rgb(double r, double g, double b) {
    return new double[] {r, g, b};
  }

  static void box(double x0, double x1, double y0, double y1, double z0, double z1, double[] c) {
    boxes.add(new Box(rgb(x0, y0, z0), rgb(x1, y1, z1), (x, y, z) -> c, null, 0));
  }

  static void lamp(double x0, double x1, double y0, double y1, double z0, double z1, double[] g) {
    boxes.add(new Box(rgb(x0, y0, z0), rgb(x1, y1, z1), null, g, 0));
  }

  static double noise(double x, double y) {
    long i = (long) Math.floor(x);
    long k = (long) Math.floor(y);
    double u = x - i;
    double v = y - k;
    u = u * u * (3 - 2 * u);
    v = v * v * (3 - 2 * v);
    return (hash(i, k) * (1 - u) + hash(i + 1, k) * u) * (1 - v)
        + (hash(i, k + 1) * (1 - u) + hash(i + 1, k + 1) * u) * v;
  }

  static double hash(long x, long y) {
    long h = x * 374761393L + y * 668265263L;
    h = (h ^ (h >>> 13)) * 1274126177L;
    return ((h ^ (h >>> 16)) & 0xffff) / 65535.0;
  }

  static Paint wood(double[] c, double seed) {
    return (x, y, z) -> {
      double grain = 0.7 + 0.5 * noise((x + z) * 2.2 + seed * 17, y * 0.09 + seed);
      return rgb(c[0] * grain, c[1] * grain, c[2] * grain);
    };
  }

  /** A worn rug, turned a little, on the floor. */
  static Paint rug(double[] ground, double[] red, double[] cream, Paint floor) {
    double cos = Math.cos(0.42);
    double sin = Math.sin(0.42);
    return (px, py, pz) -> {
      double x = (px + 14) * cos + (pz + 30) * sin;
      double z = -(px + 14) * sin + (pz + 30) * cos;
      double toEdge = Math.min(58 - Math.abs(x), 40 - Math.abs(z));
      if (toEdge < 0) {
        double[] c = floor.at(px, py, pz);
        // A little shadow where it lies.
        double k = Math.clamp(0.6 - toEdge / 5, 0.6, 1);
        return rgb(c[0] * k, c[1] * k, c[2] * k);
      }
      double wear = 0.65 + 0.3 * noise(x * 1.7, z * 1.7) + 0.35 * noise(x * 0.12, z * 0.12 + 9);
      double[] c;
      if (toEdge < 1) {
        c = ground;
      } else if (toEdge < 2) {
        c = cream;
      } else if (toEdge < 7) {
        double t = Math.abs((x + z + 600) % 5 - 2.5) + Math.abs((x - z + 600) % 5 - 2.5);
        c = t > 2 && t < 3.2 ? cream : ground;
      } else if (toEdge < 8) {
        c = cream;
      } else {
        double u = Math.abs((x + 600) % 13 - 6.5);
        double v = Math.abs((z + 600 + (Math.floor((x + 600) / 13) % 2) * 5.5) % 11 - 5.5);
        double flower = Math.hypot(u / 6.5, v / 5.5) + 0.12 * Math.cos(6 * Math.atan2(v, u));
        c = flower < 0.2 ? cream : flower < 0.42 ? ground : flower < 0.5 ? cream : red;
        if (flower > 0.85 && noise(x * 0.9, z * 0.9) > 0.62) {
          c = ground;
        }
      }
      return rgb(c[0] * wear, c[1] * wear, c[2] * wear);
    };
  }

  static void shell(double[] wall, Paint floor, double gloss) {
    boxes.add(new Box(rgb(-160, -1, -140), rgb(160, 0, 160), floor, null, gloss));
    box(-160, 160, 0, 130, -142, -140, wall);
    box(-161, -160, 0, 130, -140, 160, wall);
    box(160, 161, 0, 130, -140, 160, wall);
    box(-160, 160, 130, 131, -140, 160, rgb(0.05, 0.05, 0.05));
    box(-160, 160, 0, 130, 160, 161, rgb(0.05, 0.05, 0.05));
  }

  static void slats(double from, double to, double step, double[] wood) {
    int n = 0;
    for (double x = from; x < to; x += step) {
      boxes.add(
          new Box(
              rgb(x, 0, -140), rgb(x + step * 0.55, 110, -137), wood(wood, n++), null, 0.02));
    }
  }

  static void flightCase(double x, double z, double w, double h, double d) {
    double[] metal = rgb(0.32, 0.32, 0.33);
    box(x, x + w, 3, 3 + h, z - d, z, rgb(0.018, 0.018, 0.02));
    for (double e : new double[] {x, x + w - 1.1}) {
      box(e, e + 1.1, 3, 3 + h, z - 1, z + 0.25, metal);
    }
    for (double e : new double[] {3, 3 + h * 0.62, 3 + h - 1.1}) {
      box(x, x + w, e, e + 1.1, z - 1, z + 0.25, metal);
    }
    box(x + 1, x + 4, 0, 3, z - 4, z - 1, rgb(0.02, 0.02, 0.02));
    box(x + w - 4, x + w - 1, 0, 3, z - 4, z - 1, rgb(0.02, 0.02, 0.02));
  }

  static void amplifier(double x, double z) {
    box(x, x + 27, 1, 25, z - 11, z, rgb(0.03, 0.026, 0.022));
    box(x + 1.5, x + 25.5, 2.5, 19, z, z + 0.3, rgb(0.12, 0.095, 0.06));
    box(x + 1.5, x + 25.5, 20, 23.5, z, z + 0.3, rgb(0.2, 0.17, 0.12));
  }

  static void scene(String name) {
    boxes.clear();
    switch (name) {
      case "dark-premium" -> {
        shell(
            rgb(0.028, 0.028, 0.034),
            rug(
                rgb(0.03, 0.028, 0.036),
                rgb(0.075, 0.03, 0.032),
                rgb(0.15, 0.125, 0.1),
                (x, y, z) -> {
                  double k = 0.8 + 0.5 * noise(x * 0.2, z * 0.2);
                  return rgb(0.042 * k, 0.04 * k, 0.042 * k);
                }),
            0.09);
        slats(-78, -34, 4, rgb(0.2, 0.115, 0.06));
        slats(34, 62, 4, rgb(0.13, 0.075, 0.045));
        flightCase(24, -112, 36, 27, 20);
        amplifier(-66, -116);
        lamp(31.5, 32.1, 4, 110, -139.9, -139.4, rgb(0.15, 0.075, 0.36));
        lamp(-120, -50, 100, 128, -20, 50, rgb(9, 7.4, 5.6));
        lamp(70, 130, 110, 128, 0, 60, rgb(1.2, 1.25, 1.4));
        lamp(-40, 40, 126, 128, -120, -90, rgb(2.6, 2, 1.5));
      }
      case "vintage" -> {
        shell(
            rgb(0.05, 0.036, 0.028),
            rug(
                rgb(0.045, 0.04, 0.05),
                rgb(0.11, 0.042, 0.036),
                rgb(0.27, 0.21, 0.14),
                (x, y, z) -> {
                  double board = 0.65 + 0.5 * hash((long) Math.floor(x / 5), 3);
                  double k = board * (0.75 + 0.45 * noise(x * 1.5, z * 0.08));
                  return rgb(0.085 * k, 0.055 * k, 0.036 * k);
                }),
            0.06);
        slats(-96, 8, 4.4, rgb(0.17, 0.11, 0.068));
        for (int i = 0; i < 9; i++) {
          for (int k = 0; k < 9; k++) {
            double deep = 1 + 5 * hash(i, k + 40);
            double x = 16 + i * 6;
            boxes.add(
                new Box(
                    rgb(x, 8 + k * 6, -140),
                    rgb(x + 5.8, 13.8 + k * 6, -140 + deep),
                    wood(rgb(0.19, 0.125, 0.078), i * 9 + k),
                    null,
                    0.02));
          }
        }
        amplifier(-62, -108);
        flightCase(38, -106, 30, 22, 20);
        lamp(-26, -19, 38, 45, -126, -122, rgb(0.62, 0.37, 0.19));
        box(-23, -22, 0, 40, -126, -125, rgb(0.1, 0.07, 0.04));
        lamp(-130, -55, 98, 128, -20, 50, rgb(8, 6.6, 5));
        lamp(70, 130, 110, 128, 0, 60, rgb(1.7, 1.4, 1.1));
        lamp(-50, 50, 126, 128, -122, -90, rgb(5, 3.5, 2.2));
      }
      default -> {
        Paint paper =
            (x, y, z) -> {
              double k = 0.98 + 0.04 * noise(x * 0.05, (z + y) * 0.05);
              return rgb(0.1 * k, 0.1 * k, 0.103 * k);
            };
        boxes.add(new Box(rgb(-160, -1, -140), rgb(160, 0, 160), paper, null, 0.015));
        // The backdrop bends up from the floor in small steps, too fine to be seen.
        for (int i = 0; i < 40; i++) {
          double t = i / 40.0 * Math.PI / 2;
          double n = (i + 1) / 40.0 * Math.PI / 2;
          boxes.add(
              new Box(
                  rgb(-160, 0, -141),
                  rgb(160, 40 - 40 * Math.cos(n), -100 - 40 * Math.sin(t)),
                  paper,
                  null,
                  0));
        }
        boxes.add(new Box(rgb(-160, 0, -142), rgb(160, 130, -140), paper, null, 0));
        box(-160, 160, 0, 130, 160, 161, rgb(0.1, 0.1, 0.1));
        box(-161, -160, 0, 130, -140, 160, rgb(0.1, 0.1, 0.1));
        box(160, 161, 0, 130, -140, 160, rgb(0.1, 0.1, 0.1));
        lamp(-130, -60, 90, 128, -90, -20, rgb(4.6, 4.45, 4.25));
        lamp(70, 140, 100, 128, -10, 60, rgb(0.5, 0.5, 0.52));
      }
    }
  }

  static double[] trace(double[] o, double[] d, SplittableRandom random) {
    double[] sum = new double[3];
    double[] through = {1, 1, 1};
    for (int bounce = 0; bounce < 6; bounce++) {
      double least = 1e9;
      Box hit = null;
      int side = 0;
      for (Box box : boxes) {
        double near = -1e9;
        double far = 1e9;
        int axis = 0;
        for (int k = 0; k < 3 && near < far; k++) {
          double a = (box.low()[k] - o[k]) / d[k];
          double b = (box.high()[k] - o[k]) / d[k];
          if (a > b) {
            double t = a;
            a = b;
            b = t;
          }
          if (a > near) {
            near = a;
            axis = k;
          }
          far = Math.min(far, b);
        }
        if (near < far && near > 1e-6 && near < least) {
          least = near;
          hit = box;
          side = axis;
        }
      }
      if (hit == null) {
        break;
      }
      if (hit.glow() != null) {
        for (int c = 0; c < 3; c++) {
          sum[c] += through[c] * hit.glow()[c];
        }
        break;
      }
      double[] p = {o[0] + d[0] * least, o[1] + d[1] * least, o[2] + d[2] * least};
      double sign = d[side] > 0 ? -1 : 1;
      double grazing = Math.pow(1 - Math.abs(d[side]), 5);
      double[] next = new double[3];
      if (random.nextDouble() < hit.gloss() * (1 + 4 * grazing)) {
        for (int k = 0; k < 3; k++) {
          next[k] = (k == side ? -d[k] : d[k]) + 0.22 * (random.nextDouble() - 0.5);
        }
      } else {
        double[] c = hit.paint().at(p[0], p[1], p[2]);
        for (int k = 0; k < 3; k++) {
          through[k] *= c[k];
        }
        double turn = 2 * Math.PI * random.nextDouble();
        double r = random.nextDouble();
        next[side] = sign * Math.sqrt(1 - r);
        next[(side + 1) % 3] = Math.sqrt(r) * Math.cos(turn);
        next[(side + 2) % 3] = Math.sqrt(r) * Math.sin(turn);
      }
      double length = Math.sqrt(next[0] * next[0] + next[1] * next[1] + next[2] * next[2]);
      for (int k = 0; k < 3; k++) {
        d[k] = next[k] / length;
        if (Math.abs(d[k]) < 1e-9) {
          d[k] = 1e-9;
        }
        o[k] = p[k] + (k == side ? sign * 1e-4 : 0);
      }
    }
    return sum;
  }

  static float[][] render(int samples) {
    float[][] result = new float[3][WIDTH * HEIGHT];
    double cos = Math.cos(DOWN);
    double sin = Math.sin(DOWN);
    IntStream.range(0, HEIGHT)
        .parallel()
        .forEach(line -> {
          SplittableRandom random = new SplittableRandom(line * 7919L + 1);
          for (int column = 0; column < WIDTH; column++) {
            double[] sum = new double[3];
            for (int s = 0; s < samples; s++) {
              double x = ((column + random.nextDouble()) / WIDTH - 0.5) * PICTURE;
              double y = (0.5 - (line + random.nextDouble()) / HEIGHT) * PICTURE * 1.25;
              double turn = 2 * Math.PI * random.nextDouble();
              double r = LENS * Math.sqrt(random.nextDouble());
              double a = r * Math.cos(turn);
              double b = r * Math.sin(turn);
              double dx = x - a;
              double dy = y - b;
              double length = Math.sqrt(dx * dx + dy * dy + FOCUS * FOCUS);
              double[] o = {a, EYE + b * cos, 40 + b * sin};
              double[] d = {
                dx / length + 1e-9,
                (dy * cos - FOCUS * sin) / length + 1e-9,
                (-dy * sin - FOCUS * cos) / length + 1e-9
              };
              double[] seen = trace(o, d, random);
              for (int c = 0; c < 3; c++) {
                // A single very bright path would leave a speck.
                sum[c] += Math.min(seen[c], 6);
              }
            }
            for (int c = 0; c < 3; c++) {
              result[c][line * WIDTH + column] = (float) (sum[c] / samples);
            }
          }
        });
    return result;
  }

  /** Everything is out of focus anyway, so this takes away noise and nothing else. */
  static void smooth(float[] values) {
    float[] before = values.clone();
    for (int i = 0; i < values.length; i++) {
      int x = i % WIDTH;
      int y = i / WIDTH;
      double sum = 0;
      double weights = 0;
      for (int k = 0; k < 49; k++) {
        int column = Math.clamp(x + k % 7 - 3, 0, WIDTH - 1);
        int row = Math.clamp(y + k / 7 - 3, 0, HEIGHT - 1);
        double weight = Math.exp(-(Math.pow(k % 7 - 3, 2) + Math.pow(k / 7 - 3, 2)) / 5);
        sum += weight * before[row * WIDTH + column];
        weights += weight;
      }
      values[i] = (float) (sum / weights);
    }
  }

  static double film(double light) {
    double x = light * 1.25;
    return Math.pow(
        Math.clamp(x * (2.51 * x + 0.03) / (x * (2.43 * x + 0.59) + 0.14), 0, 1), 1 / 2.2);
  }

  static double between(float[] from, double x, double y) {
    int left = (int) Math.floor(x);
    int top = (int) Math.floor(y);
    double sum = 0;
    for (int k = 0; k < 16; k++) {
      int column = left - 1 + k % 4;
      int row = top - 1 + k / 4;
      sum +=
          spline(x - column)
              * spline(y - row)
              * from[
                  Math.clamp(row, 0, HEIGHT - 1) * WIDTH + Math.clamp(column, 0, WIDTH - 1)];
    }
    return sum;
  }

  /** Also takes away what is left of the noise. */
  static double spline(double t) {
    double a = Math.abs(t);
    return a < 1 ? 2 / 3.0 - a * a + a * a * a / 2 : a < 2 ? Math.pow(2 - a, 3) / 6 : 0;
  }

  public static void main(String[] arguments) throws Exception {
    int samples = arguments.length > 1 ? Integer.parseInt(arguments[1]) : 900;
    List<String> names =
        arguments.length > 2 ? List.of(arguments[2]) : List.of("dark-premium", "vintage", "clean");
    for (String name : names) {
      scene(name);
      float[][] light = render(samples);
      for (float[] colour : light) {
        smooth(colour);
      }
      int width = WIDTH * ENLARGED;
      int height = HEIGHT * ENLARGED;
      BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
      SplittableRandom random = new SplittableRandom(5);
      for (int i = 0; i < width * height; i++) {
        double x = (i % width + 0.5) / ENLARGED - 0.5;
        double y = (i / width + 0.5) / ENLARGED - 0.5;
        // As a camera has it. It also keeps soft walls from showing steps.
        double grain = 1.6 * (random.nextDouble() + random.nextDouble() - 1);
        int rgb = 0;
        for (int c = 0; c < 3; c++) {
          double value = 255 * film(between(light[c], x, y)) + grain;
          rgb |= (int) Math.clamp(Math.round(value), 0, 255) << (16 - 8 * c);
        }
        image.setRGB(i % width, i / width, rgb);
      }
      var writer = ImageIO.getImageWritersByFormatName("jpeg").next();
      ImageWriteParam how = writer.getDefaultWriteParam();
      how.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
      how.setCompressionQuality(0.9f);
      File file = new File(arguments[0], "room-" + name + ".jpg");
      file.delete();
      try (var out = new FileImageOutputStream(file)) {
        writer.setOutput(out);
        writer.write(null, new IIOImage(image, null, null), how);
      }
      System.out.println(file + " " + file.length());
    }
  }
}
