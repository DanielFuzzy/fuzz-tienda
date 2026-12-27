package com.cymbalvault.studio.infrastructure;

import com.cymbalvault.shared.domain.RuleViolationException;
import com.cymbalvault.studio.application.PictureComposer;
import com.cymbalvault.studio.domain.Composition.Layout;
import com.cymbalvault.studio.domain.Light;
import com.cymbalvault.studio.domain.LogoPanel;
import java.awt.image.BufferedImage;
import java.awt.image.Raster;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Arrays;
import javax.imageio.ImageIO;
import org.springframework.stereotype.Component;

/**
 * Plain arithmetic on pixels, so that it is clear what happens to the cymbal: it is shrunk evenly,
 * turned by a few degrees only if the owner allowed that, and where the mask is solid, those pixels
 * go into the picture unchanged. The logo is the only thing on top, and it never touches a whole
 * cymbal.
 */
@Component
class PlainPictureComposer implements PictureComposer {

  static final int SIDE = 1200;

  /** A little more than a picture needs, so that framing it closer doesn't blur it. */
  static final int BACKGROUND_SIDE = 1400;

  static final int FACE_SIDE = 800;

  // Shares of the side, measured on the pictures the shop used before.
  private static final double PANEL_CORNER = 0.0135;
  private static final double PANEL_MARGIN = 0.012;

  private static final double SHADOW_BLUR = 0.0135;
  private static final double SHADOW_RIGHT = 0.005;
  private static final double SHADOW_DOWN = 0.012;
  private static final float SHADOW_STRENGTH = 0.45f;

  private static final double CLOSE_UP_BLUR = 0.023;
  private static final float CLOSE_UP_LIGHT = 0.8f;

  /** Colours from 0 to 255 and opacity from 0 to 1, one array each. No opacity means solid. */
  private record Picture(int width, int height, float[][] colours, float[] opacity) {}

  /** The square part of a picture that becomes the result. One step is one pixel of the result. */
  private record Cut(double left, double top, double step, int side) {}

  /** Turns the photo around one of its points, which stays where it is. */
  private record Turn(double degrees, double x, double y) {}

  @Override
  public byte[] background(byte[] picture) {
    Picture whole = read(picture);
    int shortest = Math.min(whole.width(), whole.height());
    if (shortest < SIDE) {
      throw new RuleViolationException(
          "background_too_small",
          "The background needs at least " + SIDE + " pixels on its shorter side");
    }
    int side = Math.min(shortest, BACKGROUND_SIDE);
    Cut middle =
        new Cut(
            (whole.width() - shortest) / 2.0,
            (whole.height() - shortest) / 2.0,
            (double) shortest / side,
            side);
    return write(colours(whole, middle), side);
  }

  @Override
  public byte[] compose(Task task) {
    Picture photo = read(task.photo());
    float[] mask = matching(task.mask(), photo).colours()[0];
    Layout layout = task.layout();
    Cut cut;
    Turn turn = null;
    if (task.whole()) {
      Bounds bounds = bounds(mask, photo);
      cut = around(bounds, layout, task.rimDiameter());
      if (layout.rotation() != 0) {
        turn = new Turn(layout.rotation(), bounds.middleX(), bounds.middleY());
      }
    } else {
      cut = middle(photo);
    }
    int side = cut.side();
    float[][] cymbal = turn == null ? colours(photo, cut) : new float[3][];
    float[] solid;
    if (turn == null) {
      solid = shrink(mask, photo.width(), photo.height(), cut, false);
    } else {
      for (int c = 0; c < 3; c++) {
        cymbal[c] = turned(photo.colours()[c], photo.width(), photo.height(), cut, turn, true);
      }
      solid = turned(mask, photo.width(), photo.height(), cut, turn, false);
    }
    for (int i = 0; i < solid.length; i++) {
      // The model rarely says exactly 255.
      solid[i] = solid[i] >= 253.5f ? 1 : solid[i] / 255;
    }

    Picture studio = read(task.background());
    float[][] result =
        colours(
            studio,
            new Cut(
                layout.cropLeft() * studio.width(),
                layout.cropTop() * studio.width(),
                layout.cropSide() * studio.width() / side,
                side));
    float[] light = task.whole() ? shadow(solid, side, layout.light()) : null;
    for (float[] channel : result) {
      if (task.whole()) {
        for (int i = 0; i < channel.length; i++) {
          channel[i] *= light[i];
        }
      } else {
        blur(channel, side, CLOSE_UP_BLUR * side);
        for (int i = 0; i < channel.length; i++) {
          channel[i] *= CLOSE_UP_LIGHT;
        }
      }
    }
    for (int c = 0; c < 3; c++) {
      for (int i = 0; i < solid.length; i++) {
        result[c][i] = mix(result[c][i], cymbal[c][i], solid[i]);
      }
    }
    if (task.logo() != null) {
      addLogo(result, side, read(task.logo()), task.whole() ? solid : null);
    }
    return write(result, side);
  }

  @Override
  public byte[] face(byte[] photoFile, byte[] maskFile) {
    Picture photo = read(photoFile);
    float[] mask = matching(maskFile, photo).colours()[0];
    Bounds bounds = bounds(mask, photo);
    double longest = Math.max(bounds.width(), bounds.height());
    int side = (int) Math.min(FACE_SIDE, longest);
    double step = longest / side;
    Cut cut = new Cut(bounds.middleX() - longest / 2, bounds.middleY() - longest / 2, step, side);
    float[][] cymbal = colours(photo, cut);
    float[] solid = shrink(mask, photo.width(), photo.height(), cut, false);
    BufferedImage image = new BufferedImage(side, side, BufferedImage.TYPE_INT_ARGB);
    int[] pixels = new int[side * side];
    for (int i = 0; i < pixels.length; i++) {
      pixels[i] = round(solid[i]) << 24 | colour(cymbal, i);
    }
    image.setRGB(0, 0, side, side, pixels, 0, side);
    return png(image);
  }

  private static Picture matching(byte[] maskFile, Picture photo) {
    Picture mask = read(maskFile);
    if (photo.width() != mask.width() || photo.height() != mask.height()) {
      throw new ComposingImpossibleException(
          "The cut-out doesn't fit the photo any more. Discard it and cut the photo out again");
    }
    return mask;
  }

  /** The cymbal in a photo. The last column and row still belong to it. */
  private record Bounds(int left, int right, int top, int bottom) {
    int width() {
      return right - left + 1;
    }

    int height() {
      return bottom - top + 1;
    }

    double middleX() {
      return (left + right + 1) / 2.0;
    }

    double middleY() {
      return (top + bottom + 1) / 2.0;
    }
  }

  private static Bounds bounds(float[] mask, Picture photo) {
    int left = photo.width();
    int right = -1;
    int top = photo.height();
    int bottom = -1;
    for (int y = 0, i = 0; y < photo.height(); y++) {
      for (int x = 0; x < photo.width(); x++, i++) {
        if (mask[i] > 127) {
          left = Math.min(left, x);
          right = Math.max(right, x);
          top = Math.min(top, y);
          bottom = y;
        }
      }
    }
    if (right < 0) {
      throw new ComposingImpossibleException("No cymbal was found in this photo");
    }
    return new Bounds(left, right, top, bottom);
  }

  /** Smaller photos give a smaller picture, because enlarging would invent detail. */
  private static Cut around(Bounds bounds, Layout place, Double rimDiameter) {
    double diameter = rimDiameter != null ? rimDiameter : Math.max(bounds.width(), bounds.height());
    double wanted = diameter / place.size();
    int side = (int) Math.min(SIDE, Math.floor(wanted));
    double step = side < SIDE ? 1 : wanted / side;
    double x = bounds.middleX() - place.x() * side * step;
    double y = bounds.middleY() - place.y() * side * step;
    // Whole steps keep every pixel exactly as it is.
    return side < SIDE ? new Cut(Math.rint(x), Math.rint(y), 1, side) : new Cut(x, y, step, side);
  }

  private static Cut middle(Picture photo) {
    int shortest = Math.min(photo.width(), photo.height());
    int side = Math.min(SIDE, shortest);
    return new Cut(
        (photo.width() - shortest) / 2,
        (photo.height() - shortest) / 2,
        (double) shortest / side,
        side);
  }

  private static float[] shadow(float[] solid, int side, Light from) {
    float[] light = new float[solid.length];
    int right = (int) Math.round(SHADOW_RIGHT * side) * from.shadow();
    int down = (int) Math.round(SHADOW_DOWN * side);
    for (int y = down; y < side; y++) {
      System.arraycopy(
          solid,
          (y - down) * side + Math.max(0, -right),
          light,
          y * side + Math.max(0, right),
          side - Math.abs(right));
    }
    blur(light, side, SHADOW_BLUR * side);
    for (int i = 0; i < light.length; i++) {
      light[i] = 1 - SHADOW_STRENGTH * light[i];
    }
    return light;
  }

  private static void addLogo(float[][] result, int side, Picture logo, float[] cymbal) {
    int width = (int) Math.round(LogoPanel.WIDTH * side);
    int height = (int) Math.round(LogoPanel.HEIGHT * side);
    double corner = PANEL_CORNER * side;
    double margin = PANEL_MARGIN * side;
    double step =
        Math.max(logo.width() / (width - 2 * margin), logo.height() / (height - 2 * margin));
    // The logo sits in the middle of a square cut whose upper left corner is that of the panel.
    Cut cut =
        new Cut(
            logo.width() / 2.0 - width / 2.0 * step,
            logo.height() / 2.0 - height / 2.0 * step,
            step,
            width);
    float[][] ink = new float[3][];
    float[] visible = logo.opacity();
    if (visible == null) {
      visible = new float[logo.width() * logo.height()];
      Arrays.fill(visible, 1);
    }
    float[] opacity = shrink(visible, logo.width(), logo.height(), cut, false);
    for (int c = 0; c < 3; c++) {
      // Colours of transparent pixels mean nothing and must not bleed into the edges.
      float[] weighted = new float[visible.length];
      for (int i = 0; i < weighted.length; i++) {
        weighted[i] = logo.colours()[c][i] * visible[i];
      }
      ink[c] = shrink(weighted, logo.width(), logo.height(), cut, false);
    }
    for (int y = 0; y < height; y++) {
      for (int x = 0; x < width; x++) {
        double distance = Math.hypot(corner - x - 0.5, corner - y - 0.5);
        float panel =
            x < corner && y < corner ? (float) Math.clamp(corner - distance + 0.5, 0, 1) : 1;
        int target = (side - height + y) * side + side - width + x;
        if (cymbal != null && panel > 0 && cymbal[target] > 0.02f) {
          throw new ComposingImpossibleException(
              "The logo would cover the cymbal. Make the cymbal smaller or move it");
        }
        int source = y * width + x;
        for (int c = 0; c < 3; c++) {
          float paper = 255 * (1 - opacity[source]) + ink[c][source];
          result[c][target] = mix(result[c][target], paper, panel);
        }
      }
    }
  }

  private static float mix(float below, float above, float opacity) {
    return opacity >= 1 ? above : below + (above - below) * opacity;
  }

  private static float[][] colours(Picture picture, Cut cut) {
    float[][] result = new float[3][];
    for (int c = 0; c < 3; c++) {
      result[c] = shrink(picture.colours()[c], picture.width(), picture.height(), cut, true);
    }
    return result;
  }

  /**
   * Every new pixel is the average of the area it covers, which keeps fine grooves from forming
   * patterns. Beyond the border, the last pixel is repeated or nothing is found.
   */
  private static float[] shrink(float[] from, int width, int height, Cut cut, boolean repeat) {
    int side = cut.side();
    float[] rows = new float[height * side];
    for (int y = 0; y < height; y++) {
      average(from, y * width, 1, width, cut.left(), cut.step(), rows, y * side, 1, side, repeat);
    }
    float[] result = new float[side * side];
    for (int x = 0; x < side; x++) {
      average(rows, x, side, height, cut.top(), cut.step(), result, x, side, side, repeat);
    }
    return result;
  }

  /** Like {@link #shrink}, but reads several points inside every new pixel of the turned photo. */
  private static float[] turned(
      float[] from, int width, int height, Cut cut, Turn turn, boolean repeat) {
    int points = Math.max(2, (int) Math.ceil(cut.step()));
    double cos = Math.cos(Math.toRadians(turn.degrees()));
    double sin = Math.sin(Math.toRadians(turn.degrees()));
    float[] result = new float[cut.side() * cut.side()];
    for (int i = 0; i < result.length; i++) {
      double sum = 0;
      for (int k = 0; k < points * points; k++) {
        double x = i % cut.side() + (k % points + 0.5) / points;
        double y = i / cut.side() + (k / points + 0.5) / points;
        double right = cut.left() + x * cut.step() - turn.x();
        double below = cut.top() + y * cut.step() - turn.y();
        sum +=
            between(
                from,
                width,
                height,
                turn.x() + right * cos + below * sin - 0.5,
                turn.y() - right * sin + below * cos - 0.5,
                repeat);
      }
      result[i] = (float) (sum / (points * points));
    }
    return result;
  }

  private static double between(
      float[] from, int width, int height, double x, double y, boolean repeat) {
    int left = (int) Math.floor(x);
    int top = (int) Math.floor(y);
    double sum = 0;
    for (int k = 0; k < 4; k++) {
      int column = left + k % 2;
      int row = top + k / 2;
      if (repeat || (column >= 0 && column < width && row >= 0 && row < height)) {
        sum +=
            (1 - Math.abs(x - column))
                * (1 - Math.abs(y - row))
                * from[Math.clamp(row, 0, height - 1) * width + Math.clamp(column, 0, width - 1)];
      }
    }
    return sum;
  }

  private static void average(
      float[] from,
      int start,
      int stride,
      int length,
      double origin,
      double step,
      float[] to,
      int toStart,
      int toStride,
      int count,
      boolean repeat) {
    for (int i = 0; i < count; i++) {
      double begin = origin + i * step;
      double end = begin + step;
      double sum = 0;
      for (int k = (int) Math.floor(begin); k < end; k++) {
        double share = Math.min(k + 1, end) - Math.max(k, begin);
        if (repeat || (k >= 0 && k < length)) {
          sum += share * from[start + Math.clamp(k, 0, length - 1) * stride];
        }
      }
      to[toStart + i * toStride] = (float) (sum / step);
    }
  }

  /** Three moving averages in each direction look like a Gaussian blur. */
  private static void blur(float[] values, int side, double sigma) {
    int reach = Math.max(1, (int) Math.round((Math.sqrt(4 * sigma * sigma + 1) - 1) / 2));
    float[] line = new float[side];
    for (int pass = 0; pass < 3; pass++) {
      for (int i = 0; i < side; i++) {
        smooth(values, i * side, 1, side, reach, line);
      }
      for (int i = 0; i < side; i++) {
        smooth(values, i, side, side, reach, line);
      }
    }
  }

  private static void smooth(
      float[] values, int start, int stride, int length, int reach, float[] line) {
    for (int i = 0; i < length; i++) {
      line[i] = values[start + i * stride];
    }
    double sum = 0;
    for (int k = -reach; k <= reach; k++) {
      sum += line[Math.clamp(k, 0, length - 1)];
    }
    for (int i = 0; i < length; i++) {
      values[start + i * stride] = (float) (sum / (2 * reach + 1));
      sum += line[Math.min(i + reach + 1, length - 1)] - line[Math.max(i - reach, 0)];
    }
  }

  /** Reads the stored numbers. Java would otherwise convert grey pictures to other values. */
  private static Picture read(byte[] png) {
    try {
      BufferedImage image = ImageIO.read(new ByteArrayInputStream(png));
      if (image == null) {
        throw new IllegalStateException("Not a picture");
      }
      Raster raster = image.getRaster();
      int width = image.getWidth();
      int height = image.getHeight();
      int bands = raster.getNumBands();
      boolean grey = bands < 3;
      float scale = 255f / ((1 << raster.getSampleModel().getSampleSize(0)) - 1);
      float[][] colours = new float[3][];
      colours[0] = band(raster, 0, scale);
      colours[1] = grey ? colours[0] : band(raster, 1, scale);
      colours[2] = grey ? colours[0] : band(raster, 2, scale);
      float[] opacity = bands == 2 || bands == 4 ? band(raster, bands - 1, scale / 255) : null;
      return new Picture(width, height, colours, opacity);
    } catch (IOException exception) {
      throw new UncheckedIOException(exception);
    }
  }

  private static float[] band(Raster raster, int band, float scale) {
    int width = raster.getWidth();
    float[] values = new float[width * raster.getHeight()];
    float[] row = new float[width];
    for (int y = 0; y < raster.getHeight(); y++) {
      raster.getSamples(0, y, width, 1, band, row);
      for (int x = 0; x < width; x++) {
        values[y * width + x] = row[x] * scale;
      }
    }
    return values;
  }

  private static byte[] write(float[][] colours, int side) {
    BufferedImage image = new BufferedImage(side, side, BufferedImage.TYPE_INT_RGB);
    int[] pixels = new int[side * side];
    for (int i = 0; i < pixels.length; i++) {
      pixels[i] = colour(colours, i);
    }
    image.setRGB(0, 0, side, side, pixels, 0, side);
    return png(image);
  }

  private static int colour(float[][] colours, int i) {
    return round(colours[0][i]) << 16 | round(colours[1][i]) << 8 | round(colours[2][i]);
  }

  private static byte[] png(BufferedImage image) {
    ByteArrayOutputStream png = new ByteArrayOutputStream();
    try {
      ImageIO.write(image, "png", png);
    } catch (IOException exception) {
      throw new UncheckedIOException(exception);
    }
    return png.toByteArray();
  }

  private static int round(float value) {
    return Math.clamp(Math.round(value), 0, 255);
  }
}
