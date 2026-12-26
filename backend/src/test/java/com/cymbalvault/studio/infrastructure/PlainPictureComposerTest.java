package com.cymbalvault.studio.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cymbalvault.shared.domain.RuleViolationException;
import com.cymbalvault.studio.application.PictureComposer.ComposingImpossibleException;
import com.cymbalvault.studio.application.PictureComposer.Task;
import com.cymbalvault.studio.domain.Placement;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Random;
import java.util.function.IntBinaryOperator;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

class PlainPictureComposerTest {

  private static final int BLUE = 0x203060;
  private static final int LOGO = 0x8020c0;

  private final PlainPictureComposer composer = new PlainPictureComposer();
  private final byte[] studio = picture(1200, 1200, (_, _) -> BLUE);
  private final byte[] logo = picture(300, 100, (_, _) -> LOGO);

  @Test
  void everySolidPixelOfTheCymbalStaysAsItWas() throws IOException {
    // Noise shows every kind of change.
    BufferedImage photo = read(noise(700, 600));
    byte[] mask = disc(700, 600, 340, 310, 200);
    BufferedImage made =
        read(composer.compose(new Task(png(photo), mask, true, studio, Placement.USUAL, logo)));

    int side = made.getWidth();
    assertThat(side).as("never enlarged").isEqualTo((int) (401 / 0.86));
    int left = (int) Math.rint(340.5 - side / 2.0);
    int top = (int) Math.rint(310.5 - side / 2.0);
    int compared = 0;
    for (int y = 0; y < side; y++) {
      for (int x = 0; x < side; x++) {
        if (Math.hypot(x + left - 340, y + top - 310) <= 200) {
          assertThat(made.getRGB(x, y)).isEqualTo(photo.getRGB(x + left, y + top));
          compared++;
        }
      }
    }
    assertThat(compared).isGreaterThan(125_000);
  }

  @Test
  void largePhotosAreAveragedAndNothingElse() throws IOException {
    BufferedImage photo = read(noise(2400, 2400));
    byte[] all = picture(2400, 2400, (_, _) -> 0xffffff);
    BufferedImage made =
        read(composer.compose(new Task(png(photo), all, false, studio, null, null)));

    assertThat(made.getWidth()).isEqualTo(1200);
    for (int i = 0; i < 1200; i += 7) {
      int red = 0;
      for (int k = 0; k < 4; k++) {
        red += photo.getRGB(2 * i + k % 2, 2 * i + k / 2) >> 16 & 0xff;
      }
      assertThat(made.getRGB(i, i) >> 16 & 0xff).isEqualTo(Math.round(red / 4f));
    }
  }

  @Test
  void cymbalSitsWhereTheOwnerPlacedItAndTheRoomStaysAroundIt() throws IOException {
    byte[] photo = picture(2000, 2000, (_, _) -> 0xc0a040);
    byte[] mask = disc(2000, 2000, 900, 1100, 800);
    BufferedImage made =
        read(
            composer.compose(
                new Task(photo, mask, true, studio, new Placement(0.4, 0.45, 0.6), logo)));

    assertThat(made.getWidth()).isEqualTo(1200);
    assertThat(colour(made, 480, 540)).isEqualTo(0xc0a040);
    assertThat(colour(made, 480 - 355, 540)).isEqualTo(0xc0a040);
    assertThat(colour(made, 480, 540 - 355)).isEqualTo(0xc0a040);
    assertThat(colour(made, 480 - 365, 540)).isNotEqualTo(0xc0a040);
    assertThat(colour(made, 1190, 10)).isEqualTo(BLUE);
    assertThat(colour(made, 1199, 1199)).as("white panel").isEqualTo(0xffffff);
    assertThat(colour(made, 1020, 1145)).as("logo").isEqualTo(LOGO);
    assertThat(colour(made, 842, 1089)).as("beside the panel").isEqualTo(BLUE);
  }

  @Test
  void logoNeverCoversAWholeCymbal() {
    byte[] photo = noise(1500, 1500);
    byte[] mask = disc(1500, 1500, 750, 750, 700);
    Placement low = new Placement(0.55, 0.55, 0.9);
    assertThatThrownBy(() -> composer.compose(new Task(photo, mask, true, studio, low, logo)))
        .isInstanceOf(ComposingImpossibleException.class);
    composer.compose(new Task(photo, mask, true, studio, low, null));
    composer.compose(new Task(photo, mask, true, studio, Placement.USUAL, logo));
  }

  @Test
  void picturesThatDoNotFitAreRefused() {
    assertThatThrownBy(() ->
            composer.compose(
                new Task(
                    noise(50, 50), disc(40, 50, 20, 20, 10), true, studio, Placement.USUAL, null)))
        .isInstanceOf(ComposingImpossibleException.class);
    assertThatThrownBy(() -> composer.background(noise(1300, 1100)))
        .isInstanceOf(RuleViolationException.class);
  }

  @Test
  void faceIsTheCymbalAloneFromRimToRim() throws IOException {
    BufferedImage photo = read(noise(700, 600));
    BufferedImage face = read(composer.face(png(photo), disc(700, 600, 340, 310, 200)));
    assertThat(face.getWidth()).as("never enlarged").isEqualTo(401);
    assertThat(face.getRGB(0, 0) >>> 24).as("beside the cymbal").isZero();
    for (int i = 0; i < 401; i++) {
      assertThat(face.getRGB(i, 200)).isEqualTo(photo.getRGB(140 + i, 310));
    }
    assertThat(
            read(composer.face(noise(2400, 2400), disc(2400, 2400, 1200, 1200, 1100))).getWidth())
        .isEqualTo(PlainPictureComposer.FACE_SIDE);
    assertThatThrownBy(() -> composer.face(noise(50, 50), picture(50, 50, (_, _) -> 0)))
        .isInstanceOf(ComposingImpossibleException.class);
  }

  @Test
  void backgroundIsTheMiddleOfThePhoto() throws IOException {
    byte[] wide = picture(2400, 1200, (x, _) -> x < 600 || x >= 1800 ? 0xff0000 : BLUE);
    BufferedImage made = read(composer.background(wide));
    assertThat(made.getWidth()).isEqualTo(1200);
    assertThat(colour(made, 0, 600)).isEqualTo(BLUE);
    assertThat(colour(made, 1199, 600)).isEqualTo(BLUE);
  }

  private static int colour(BufferedImage image, int x, int y) {
    return image.getRGB(x, y) & 0xffffff;
  }

  private static byte[] noise(int width, int height) {
    Random random = new Random(1);
    return picture(width, height, (_, _) -> random.nextInt(0x1000000));
  }

  /** Grey, as the cut-out service sends it. */
  private static byte[] disc(int width, int height, int centreX, int centreY, int radius) {
    BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_BYTE_GRAY);
    for (int y = 0; y < height; y++) {
      for (int x = 0; x < width; x++) {
        boolean inside = Math.hypot(x - centreX, y - centreY) <= radius;
        image.getRaster().setSample(x, y, 0, inside ? 255 : 0);
      }
    }
    return png(image);
  }

  private static byte[] picture(int width, int height, IntBinaryOperator colour) {
    BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
    for (int y = 0; y < height; y++) {
      for (int x = 0; x < width; x++) {
        image.setRGB(x, y, colour.applyAsInt(x, y));
      }
    }
    return png(image);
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

  private static BufferedImage read(byte[] png) throws IOException {
    return ImageIO.read(new ByteArrayInputStream(png));
  }
}
