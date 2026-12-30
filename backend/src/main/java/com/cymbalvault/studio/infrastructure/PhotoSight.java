package com.cymbalvault.studio.infrastructure;

import com.cymbalvault.studio.domain.Light;
import com.cymbalvault.studio.domain.Pose;
import com.cymbalvault.studio.domain.Sight;
import com.cymbalvault.studio.domain.Warmth;
import com.cymbalvault.studio.infrastructure.Pixels.Picture;

/**
 * Works out from the pixels how a cymbal was photographed. It only measures: the photo stays as it
 * is.
 */
final class PhotoSight {

  /** Rounder than this, nobody can tell to which side the cymbal is turned. */
  private static final double STRAIGHT_ON = 0.985;

  private static final double NEARLY_ROUND = 0.96;

  /** How far from the middle of the rim the hole can seem to be, in diameters. */
  private static final double FURTHEST = 0.17;

  private static final double BESIDE = 0.035;

  /** Mounting holes are about half an inch wide, on cymbals from 8 to 24 inches. */
  private static final double[] RADII = {0.012, 0.018, 0.026};

  private static final double DARKER = 22;
  private static final int SECTORS = 8;
  private static final double ONE_SIDED = 0.025;
  private static final double GREY = 0.3;

  /**
   * @param middleX middle of the rim in the photo
   * @param diameter of the rim along its long axis, in pixels
   */
  record Measured(double middleX, double middleY, double diameter, Sight sight) {
    double holeX() {
      return middleX + sight.pose().holeX() * diameter;
    }

    double holeY() {
      return middleY + sight.pose().holeY() * diameter;
    }
  }

  private record Hole(double along, double beside, double darker) {}

  private final Picture photo;
  private final float[] mask;
  private float[] smooth;
  private double middleX;
  private double middleY;
  private double diameter;
  private double roundness;
  private double acrossX;
  private double acrossY;

  private PhotoSight(Picture photo, float[] mask) {
    this.photo = photo;
    this.mask = mask;
  }

  static Measured of(Picture photo, float[] mask) {
    PhotoSight sight = new PhotoSight(photo, mask);
    sight.measureRim();
    return new Measured(
        sight.middleX,
        sight.middleY,
        sight.diameter,
        new Sight(sight.pose(), sight.light(), sight.warmth()));
  }

  /** The ellipse with the same middle and spread as everything that was cut out. */
  private void measureRim() {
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
    middleX = sumX / count;
    middleY = sumY / count;
    double xx = sumXx / count - middleX * middleX;
    double yy = sumYy / count - middleY * middleY;
    double xy = sumXy / count - middleX * middleY;
    double spread = Math.hypot((xx - yy) / 2, xy);
    double middle = (xx + yy) / 2;
    diameter = 4 * Math.sqrt(middle + spread);
    roundness = Math.sqrt(Math.max(0, middle - spread) / (middle + spread));
    double longAxis = Math.atan2(2 * xy, xx - yy) / 2;
    // The short axis, upwards.
    acrossX = Math.sin(longAxis);
    acrossY = -Math.cos(longAxis);
    if (acrossY > 0 || roundness >= STRAIGHT_ON) {
      acrossX = roundness >= STRAIGHT_ON ? 0 : -acrossX;
      acrossY = roundness >= STRAIGHT_ON ? -1 : -acrossY;
    }
  }

  private Pose pose() {
    smooth = smooth();
    Hole hole = hole();
    boolean found = hole != null;
    // The bell stands out, so it seems to lie on the side that the cymbal faces.
    double along = found ? hole.along() : Math.sqrt(1 - roundness * roundness) * 0.12;
    double beside = found ? hole.beside() : 0;
    double x = acrossX * along - acrossY * beside;
    double y = acrossY * along + acrossX * beside;
    double side = along < 0 ? -1 : 1;
    // An almost round outline hardly has a short axis. There the hole tells more, if it is off.
    boolean byHole = found && roundness > NEARLY_ROUND && Math.hypot(x, y) > 0.025;
    double towards =
        byHole
            ? Math.atan2(-y, x)
            : roundness >= STRAIGHT_ON ? Math.PI / 2 : Math.atan2(-acrossY * side, acrossX * side);
    return new Pose(Math.min(1, roundness), Math.toDegrees(towards), x, y, found);
  }

  /** The dark round spot near the line on which it has to be. Letters are not round. */
  private Hole hole() {
    double furthest = Math.min(FURTHEST, 0.09 + 0.2 * Math.sqrt(1 - roundness * roundness));
    double step = Math.max(0.0025, 1 / diameter);
    // The rounder the outline, the less is known about the line.
    double unsure = Math.clamp((roundness - 0.9) / (NEARLY_ROUND - 0.9), 0, 1);
    double besides = BESIDE + (furthest - BESIDE) * unsure;
    Hole best = null;
    for (double along = -furthest; along <= furthest; along += step) {
      for (double beside = -besides; beside <= besides; beside += step) {
        for (double radius : RADII) {
          double darker = darker(along, beside, radius);
          if (darker > DARKER && (best == null || darker > best.darker())) {
            best = new Hole(along, beside, darker);
          }
        }
      }
    }
    return best;
  }

  /** By how much a disc is darker than the metal on its brightest and on its darkest side. */
  private double darker(double along, double beside, double radius) {
    double x = middleX + (acrossX * along - acrossY * beside) * diameter;
    double y = middleY + (acrossY * along + acrossX * beside) * diameter;
    double inside = brightness(x, y);
    double least = 1e9;
    double sum = 0;
    for (int k = 0; k < SECTORS; k++) {
      double angle = 2 * Math.PI * k / SECTORS;
      double right = Math.cos(angle) * diameter;
      double down = Math.sin(angle) * diameter;
      inside = Math.max(inside, brightness(x + 0.55 * radius * right, y + 0.55 * radius * down));
      double around =
          (brightness(x + 1.6 * radius * right, y + 1.6 * radius * down)
                  + brightness(x + 2.1 * radius * right, y + 2.1 * radius * down))
              / 2;
      least = Math.min(least, around);
      sum += around;
    }
    return least - inside < DARKER / 2 ? 0 : (least + sum / SECTORS) / 2 - inside;
  }

  private double brightness(double x, double y) {
    int column = (int) Math.round(x);
    int row = (int) Math.round(y);
    boolean outside = column < 0 || row < 0 || column >= photo.width() || row >= photo.height();
    return outside ? 0 : smooth[row * photo.width() + column];
  }

  /**
   * Without the noise of the camera. What was cut away counts as black, because that is how the
   * cut-out marks a hole.
   */
  private float[] smooth() {
    float[] values = new float[mask.length];
    for (int i = 0; i < values.length; i++) {
      values[i] = mask[i] > 127 ? (float) luminance(i) : 0;
    }
    Pixels.blur(values, photo.width(), 0.004 * diameter);
    return values;
  }

  private double luminance(int i) {
    float[][] c = photo.colours();
    return 0.2126 * c[0][i] + 0.7152 * c[1][i] + 0.0722 * c[2][i];
  }

  private Light light() {
    double sum = 0;
    double right = 0;
    for (int y = 0; y < photo.height(); y += 2) {
      for (int x = 0; x < photo.width(); x += 2) {
        int i = y * photo.width() + x;
        if (mask[i] > 127) {
          double value = luminance(i);
          sum += value;
          right += value * (x - middleX) / diameter;
        }
      }
    }
    double lean = sum == 0 ? 0 : right / sum;
    return Math.abs(lean) < ONE_SIDED / 2 ? Light.ABOVE : lean < 0 ? Light.LEFT : Light.RIGHT;
  }

  /** The metal has a colour of its own, so only grey things beside it can tell. */
  private Warmth warmth() {
    double red = 0;
    double blue = 0;
    int count = 0;
    int seen = 0;
    float[][] c = photo.colours();
    for (int i = 0; i < mask.length; i += 7) {
      if (mask[i] > 1) {
        continue;
      }
      seen++;
      double most = Math.max(c[0][i], Math.max(c[1][i], c[2][i]));
      double least = Math.min(c[0][i], Math.min(c[1][i], c[2][i]));
      if (most > 40 && most < 245 && (most - least) / most < GREY) {
        red += c[0][i];
        blue += c[2][i];
        count++;
      }
    }
    if (count < 200 || count < seen / 10) {
      return Warmth.NEUTRAL;
    }
    double ratio = red / blue;
    return ratio > 1.13 ? Warmth.WARM : ratio < 0.87 ? Warmth.COOL : Warmth.NEUTRAL;
  }
}
