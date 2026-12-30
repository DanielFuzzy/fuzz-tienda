package com.cymbalvault.studio.infrastructure;

import com.cymbalvault.studio.application.PictureComposer.ComposingImpossibleException;
import java.awt.image.BufferedImage;
import java.awt.image.Raster;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import javax.imageio.ImageIO;

/** The arithmetic that studio pictures and photoshoots share. Nothing here invents a pixel. */
final class Pixels {

  private Pixels() {}

  /** Colours from 0 to 255 and opacity from 0 to 1, one array each. No opacity means solid. */
  record Picture(int width, int height, float[][] colours, float[] opacity) {}

  /** The part of a picture that becomes the result. One step is one pixel of the result. */
  record Cut(double left, double top, double step, int width, int height) {
    /** A square one. */
    Cut(double left, double top, double step, int side) {
      this(left, top, step, side, side);
    }
  }

  /** Turns the photo around one of its points, which stays where it is. */
  record Turn(double degrees, double x, double y) {}

  static Picture matching(byte[] maskFile, Picture photo) {
    Picture mask = read(maskFile);
    if (photo.width() != mask.width() || photo.height() != mask.height()) {
      throw new ComposingImpossibleException(
          "The cut-out doesn't fit the photo any more. Discard it and cut the photo out again");
    }
    return mask;
  }

  /** The cymbal in a photo. The last column and row still belong to it. */
  record Bounds(int left, int right, int top, int bottom) {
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

  static Bounds bounds(float[] mask, Picture photo) {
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

  static float mix(float below, float above, float opacity) {
    return opacity >= 1 ? above : below + (above - below) * opacity;
  }

  static float[][] colours(Picture picture, Cut cut) {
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
  static float[] shrink(float[] from, int width, int height, Cut cut, boolean repeat) {
    int across = cut.width();
    float[] rows = new float[height * across];
    for (int y = 0; y < height; y++) {
      average(
          from, y * width, 1, width, cut.left(), cut.step(), rows, y * across, 1, across, repeat);
    }
    float[] result = new float[across * cut.height()];
    for (int x = 0; x < across; x++) {
      average(
          rows, x, across, height, cut.top(), cut.step(), result, x, across, cut.height(), repeat);
    }
    return result;
  }

  /** Like {@link #shrink}, but reads several points inside every new pixel of the turned photo. */
  static float[] turned(float[] from, int width, int height, Cut cut, Turn turn, boolean repeat) {
    int points = Math.max(2, (int) Math.ceil(cut.step()));
    double cos = Math.cos(Math.toRadians(turn.degrees()));
    double sin = Math.sin(Math.toRadians(turn.degrees()));
    float[] result = new float[cut.width() * cut.height()];
    for (int i = 0; i < result.length; i++) {
      double sum = 0;
      for (int k = 0; k < points * points; k++) {
        double x = i % cut.width() + (k % points + 0.5) / points;
        double y = i / cut.width() + (k / points + 0.5) / points;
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

  /** For rooms and stands only: points between the pixels are guessed, never those of a cymbal. */
  static float[] stretched(float[] from, int width, int height, Cut cut) {
    float[] result = new float[cut.width() * cut.height()];
    for (int i = 0; i < result.length; i++) {
      double x = cut.left() + (i % cut.width() + 0.5) * cut.step() - 0.5;
      double y = cut.top() + (i / cut.width() + 0.5) * cut.step() - 0.5;
      boolean outside = x < -1 || y < -1 || x > width || y > height;
      result[i] = outside ? 0 : (float) between(from, width, height, x, y, true);
    }
    return result;
  }

  static double between(float[] from, int width, int height, double x, double y, boolean repeat) {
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

  static void average(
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
  static void blur(float[] values, int width, double sigma) {
    int height = values.length / width;
    int reach = Math.max(1, (int) Math.round((Math.sqrt(4 * sigma * sigma + 1) - 1) / 2));
    float[] line = new float[Math.max(width, height)];
    for (int pass = 0; pass < 3; pass++) {
      for (int y = 0; y < height; y++) {
        smooth(values, y * width, 1, width, reach, line);
      }
      for (int x = 0; x < width; x++) {
        smooth(values, x, width, height, reach, line);
      }
    }
  }

  static void smooth(float[] values, int start, int stride, int length, int reach, float[] line) {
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
  static Picture read(byte[] png) {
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

  static float[] band(Raster raster, int band, float scale) {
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

  static byte[] write(float[][] colours, int width) {
    int height = colours[0].length / width;
    BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
    int[] pixels = new int[width * height];
    for (int i = 0; i < pixels.length; i++) {
      pixels[i] = colour(colours, i);
    }
    image.setRGB(0, 0, width, height, pixels, 0, width);
    return png(image);
  }

  static int colour(float[][] colours, int i) {
    return round(colours[0][i]) << 16 | round(colours[1][i]) << 8 | round(colours[2][i]);
  }

  static byte[] png(BufferedImage image) {
    ByteArrayOutputStream png = new ByteArrayOutputStream();
    try {
      ImageIO.write(image, "png", png);
    } catch (IOException exception) {
      throw new UncheckedIOException(exception);
    }
    return png.toByteArray();
  }

  static int round(float value) {
    return Math.clamp(Math.round(value), 0, 255);
  }
}
