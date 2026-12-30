package com.cymbalvault.studio.infrastructure;

import static com.cymbalvault.studio.infrastructure.Pixels.blur;
import static com.cymbalvault.studio.infrastructure.Pixels.bounds;
import static com.cymbalvault.studio.infrastructure.Pixels.colour;
import static com.cymbalvault.studio.infrastructure.Pixels.colours;
import static com.cymbalvault.studio.infrastructure.Pixels.matching;
import static com.cymbalvault.studio.infrastructure.Pixels.mix;
import static com.cymbalvault.studio.infrastructure.Pixels.png;
import static com.cymbalvault.studio.infrastructure.Pixels.read;
import static com.cymbalvault.studio.infrastructure.Pixels.round;
import static com.cymbalvault.studio.infrastructure.Pixels.shrink;
import static com.cymbalvault.studio.infrastructure.Pixels.stretched;
import static com.cymbalvault.studio.infrastructure.Pixels.write;

import com.cymbalvault.studio.application.Checksum;
import com.cymbalvault.studio.application.PictureComposer.ComposingImpossibleException;
import com.cymbalvault.studio.application.ShotComposer;
import com.cymbalvault.studio.domain.Light;
import com.cymbalvault.studio.domain.Shot.Box;
import com.cymbalvault.studio.domain.Shot.Made;
import com.cymbalvault.studio.domain.Stage;
import com.cymbalvault.studio.domain.Stand;
import com.cymbalvault.studio.infrastructure.Pixels.Bounds;
import com.cymbalvault.studio.infrastructure.Pixels.Cut;
import com.cymbalvault.studio.infrastructure.Pixels.Picture;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import org.springframework.stereotype.Component;

/**
 * Room, stand, shadow, cymbal, in this order. The shadow is applied before the cymbal, and nothing
 * is applied after it, so no light, colour or filter of the room can reach the metal.
 */
@Component
class PlainShotComposer implements ShotComposer {

  /** Raise it when the arithmetic changes, so that it is known which pictures would differ. */
  static final int PROCESS = 1;

  static final int WIDTH = 1600;
  static final int LEAST_WIDTH = 480;
  private static final int SMALL_WIDTH = 400;

  private static final double SHADOW_BLUR = 0.03;
  private static final double SHADOW_RIGHT = 0.014;
  private static final double SHADOW_DOWN = 0.03;
  private static final float SHADOW_STRENGTH = 0.6f;

  private static final double CLOSE_UP_BLUR = 0.023;
  private static final float CLOSE_UP_LIGHT = 0.8f;

  /** Share of the diameter that a picture of the bell is wide. */
  private static final double BELL = 0.5;

  /** The stands are drawn from the front, so a cymbal that leans to one side would not fit them. */
  private static final double LEANS = Math.toRadians(20);

  private static final double ROUND = 0.93;

  @Override
  public Result compose(Task task) {
    Picture photo = read(task.photo());
    float[] mask = matching(task.mask(), photo).colours()[0];
    return task.stage() == null ? closeUp(task, photo, mask) : whole(task, photo, mask);
  }

  private static Result whole(Task task, Picture photo, float[] mask) {
    Bounds bounds = bounds(mask, photo);
    double diameter =
        task.rimDiameter() != null ? task.rimDiameter() : Math.max(bounds.width(), bounds.height());
    Stage stage = task.stage();
    double wanted = diameter / stage.size();
    // Smaller photos give a smaller picture, because enlarging would invent detail.
    int width = even(Math.min(WIDTH, wanted));
    requireSize(width);
    int height = heightOf(width);
    double step = wanted >= WIDTH ? wanted / width : 1;
    double left = bounds.middleX() - stage.x() * width * step;
    double top = bounds.middleY() - stage.y() * height * step;
    // Whole steps keep every pixel exactly as it is.
    Cut cut =
        step == 1
            ? new Cut(Math.rint(left), Math.rint(top), 1, width, height)
            : new Cut(left, top, step, width, height);
    float[][] cymbal = colours(photo, cut);
    float[] solid = solid(mask, photo, cut);

    float[][] result = room(read(task.scene()), width, height);
    Stand stand = fits(mask, photo) ? task.stand() : Stand.NONE;
    if (stand != Stand.NONE) {
      add(stand, result, width, stage, diameter / step / task.inches());
    }
    darken(result, shadow(solid, width, height, task.light()));
    byte[] empty = write(result, width);
    put(cymbal, solid, result);

    int boxLeft = Math.max(0, (int) Math.floor((bounds.left() - cut.left()) / step));
    int boxTop = Math.max(0, (int) Math.floor((bounds.top() - cut.top()) / step));
    int boxRight = Math.min(width, (int) Math.ceil((bounds.right() + 1 - cut.left()) / step));
    int boxBottom = Math.min(height, (int) Math.ceil((bounds.bottom() + 1 - cut.top()) / step));
    Box box =
        new Box(
            (double) boxLeft / width,
            (double) boxTop / height,
            (double) (boxRight - boxLeft) / width,
            (double) (boxBottom - boxTop) / height);
    byte[] alone =
        alone(cymbal, solid, width, boxLeft, boxTop, boxRight - boxLeft, boxBottom - boxTop);
    byte[] picture = write(result, width);
    return new Result(
        picture,
        small(result, width),
        empty,
        alone,
        facts(task, picture, width, height, stand, box));
  }

  private static Result closeUp(Task task, Picture photo, float[] mask) {
    double across;
    double middleX;
    double middleY;
    if (task.aroundTheBell()) {
      Bounds bounds = bounds(mask, photo);
      across = BELL * Math.min(bounds.width(), bounds.height());
      middleX = bounds.middleX();
      middleY = bounds.middleY();
    } else {
      across = Math.min(photo.width(), photo.height() / Stage.HEIGHT);
      middleX = photo.width() / 2.0;
      middleY = photo.height() / 2.0;
    }
    int width = even(Math.min(WIDTH, across));
    requireSize(width);
    int height = heightOf(width);
    double step = across >= WIDTH ? across / width : 1;
    double left = middleX - width * step / 2;
    double top = middleY - height * step / 2;
    Cut cut =
        step == 1
            ? new Cut(Math.rint(left), Math.rint(top), 1, width, height)
            : new Cut(left, top, step, width, height);
    float[][] result = room(read(task.scene()), width, height);
    for (float[] channel : result) {
      blur(channel, width, CLOSE_UP_BLUR * width);
      for (int i = 0; i < channel.length; i++) {
        channel[i] *= CLOSE_UP_LIGHT;
      }
    }
    put(colours(photo, cut), solid(mask, photo, cut), result);
    byte[] picture = write(result, width);
    return new Result(
        picture,
        small(result, width),
        null,
        null,
        facts(task, picture, width, height, Stand.NONE, null));
  }

  private static Made facts(
      Task task, byte[] picture, int width, int height, Stand stand, Box box) {
    return new Made(
        width,
        height,
        picture.length,
        Checksum.of(picture),
        Checksum.of(task.photo()),
        stand,
        box,
        PROCESS);
  }

  private static byte[] small(float[][] result, int width) {
    int height = result[0].length / width;
    Cut cut = new Cut(0, 0, (double) width / SMALL_WIDTH, SMALL_WIDTH, SMALL_WIDTH / 4 * 5);
    float[][] less = new float[3][];
    for (int c = 0; c < 3; c++) {
      less[c] = shrink(result[c], width, height, cut, true);
    }
    return write(less, SMALL_WIDTH);
  }

  private static void requireSize(int width) {
    if (width < LEAST_WIDTH) {
      throw new ComposingImpossibleException(
          "The cymbal is too small in this photo. Use the original from the camera");
    }
  }

  /** A multiple of four, so that the height is a whole number too. */
  private static int even(double width) {
    return (int) width / 4 * 4;
  }

  private static int heightOf(int width) {
    return width / 4 * 5;
  }

  private static float[] solid(float[] mask, Picture photo, Cut cut) {
    float[] solid = shrink(mask, photo.width(), photo.height(), cut, false);
    for (int i = 0; i < solid.length; i++) {
      // The model rarely says exactly 255.
      solid[i] = solid[i] >= 253.5f ? 1 : solid[i] / 255;
    }
    return solid;
  }

  /** The largest part of the room that has the shape of the picture, from its middle. */
  private static float[][] room(Picture scene, int width, int height) {
    double step = Math.min((double) scene.width() / width, (double) scene.height() / height);
    Cut cut =
        new Cut(
            (scene.width() - width * step) / 2,
            (scene.height() - height * step) / 2,
            step,
            width,
            height);
    if (step >= 1) {
      return colours(scene, cut);
    }
    float[][] result = new float[3][];
    for (int c = 0; c < 3; c++) {
      result[c] = stretched(scene.colours()[c], scene.width(), scene.height(), cut);
    }
    return result;
  }

  /**
   * As large as it would be behind this cymbal.
   *
   * @param perInch pixels of the result
   */
  private static void add(Stand stand, float[][] result, int width, Stage stage, double perInch) {
    Picture drawn = read(resource(stand.file()));
    int height = result[0].length / width;
    double step = Stand.PER_INCH / perInch;
    Cut cut =
        new Cut(
            Stand.MIDDLE_X - stage.x() * width * step,
            Stand.MIDDLE_Y - stage.y() * height * step,
            step,
            width,
            height);
    float[] opacity = reduced(drawn.opacity(), drawn, cut);
    for (int c = 0; c < 3; c++) {
      // Colours of transparent pixels mean nothing and must not bleed into the edges.
      float[] weighted = new float[drawn.opacity().length];
      for (int i = 0; i < weighted.length; i++) {
        weighted[i] = drawn.colours()[c][i] * drawn.opacity()[i];
      }
      float[] ink = reduced(weighted, drawn, cut);
      for (int i = 0; i < ink.length; i++) {
        result[c][i] = result[c][i] * (1 - opacity[i]) + ink[i];
      }
    }
  }

  /** Beyond the picture of the stand there is nothing. Its lower end is below every picture. */
  private static float[] reduced(float[] values, Picture drawn, Cut cut) {
    if (cut.step() >= 1) {
      return shrink(values, drawn.width(), drawn.height(), cut, false);
    }
    return stretched(values, drawn.width(), drawn.height(), cut);
  }

  static byte[] resource(String name) {
    try (InputStream file = PlainShotComposer.class.getResourceAsStream("/studio/" + name)) {
      return file.readAllBytes();
    } catch (IOException exception) {
      throw new UncheckedIOException(exception);
    }
  }

  private static float[] shadow(float[] solid, int width, int height, Light from) {
    float[] light = new float[solid.length];
    int right = (int) Math.round(SHADOW_RIGHT * width) * from.shadow();
    int down = (int) Math.round(SHADOW_DOWN * width);
    for (int y = down; y < height; y++) {
      System.arraycopy(
          solid,
          (y - down) * width + Math.max(0, -right),
          light,
          y * width + Math.max(0, right),
          width - Math.abs(right));
    }
    blur(light, width, SHADOW_BLUR * width);
    for (int i = 0; i < light.length; i++) {
      light[i] = 1 - SHADOW_STRENGTH * light[i];
    }
    return light;
  }

  private static void darken(float[][] result, float[] light) {
    for (float[] channel : result) {
      for (int i = 0; i < channel.length; i++) {
        channel[i] *= light[i];
      }
    }
  }

  private static void put(float[][] cymbal, float[] solid, float[][] result) {
    for (int c = 0; c < 3; c++) {
      for (int i = 0; i < solid.length; i++) {
        result[c][i] = mix(result[c][i], cymbal[c][i], solid[i]);
      }
    }
  }

  private static byte[] alone(
      float[][] cymbal, float[] solid, int stride, int left, int top, int width, int height) {
    BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
    int[] row = new int[width];
    for (int y = 0; y < height; y++) {
      for (int x = 0; x < width; x++) {
        int i = (top + y) * stride + left + x;
        row[x] = round(solid[i] * 255) << 24 | colour(cymbal, i);
      }
      image.setRGB(0, y, width, 1, row, 0, width);
    }
    return png(image);
  }

  /** From the front, or tipped towards the viewer. */
  private static boolean fits(float[] mask, Picture photo) {
    double count = 0;
    double sumX = 0;
    double sumY = 0;
    double sumXx = 0;
    double sumYy = 0;
    double sumXy = 0;
    for (int y = 0, i = 0; y < photo.height(); y++) {
      for (int x = 0; x < photo.width(); x++, i++) {
        if (mask[i] > 127) {
          count++;
          sumX += x;
          sumY += y;
          sumXx += (double) x * x;
          sumYy += (double) y * y;
          sumXy += (double) x * y;
        }
      }
    }
    double xx = sumXx / count - sumX / count * (sumX / count);
    double yy = sumYy / count - sumY / count * (sumY / count);
    double xy = sumXy / count - sumX / count * (sumY / count);
    double spread = Math.hypot((xx - yy) / 2, xy);
    double middle = (xx + yy) / 2;
    double round = Math.sqrt(Math.max(0, middle - spread) / (middle + spread));
    return round >= ROUND || Math.abs(Math.atan2(2 * xy, xx - yy) / 2) <= LEANS;
  }
}
