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
import static com.cymbalvault.studio.infrastructure.Pixels.turned;
import static com.cymbalvault.studio.infrastructure.Pixels.write;

import com.cymbalvault.shared.domain.RuleViolationException;
import com.cymbalvault.studio.application.PictureComposer;
import com.cymbalvault.studio.domain.Composition.Layout;
import com.cymbalvault.studio.domain.Light;
import com.cymbalvault.studio.domain.LogoPanel;
import com.cymbalvault.studio.infrastructure.Pixels.Bounds;
import com.cymbalvault.studio.infrastructure.Pixels.Cut;
import com.cymbalvault.studio.infrastructure.Pixels.Picture;
import com.cymbalvault.studio.infrastructure.Pixels.Turn;
import java.awt.image.BufferedImage;
import java.util.Arrays;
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
    int side = cut.width();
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
}
