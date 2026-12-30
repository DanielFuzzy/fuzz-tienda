package com.cymbalvault.studio.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import com.cymbalvault.studio.application.Checksum;
import com.cymbalvault.studio.application.PictureComposer.ComposingImpossibleException;
import com.cymbalvault.studio.application.ShotComposer.Result;
import com.cymbalvault.studio.application.ShotComposer.Task;
import com.cymbalvault.studio.domain.Light;
import com.cymbalvault.studio.domain.Shot.Box;
import com.cymbalvault.studio.domain.Shot.Scenery;
import com.cymbalvault.studio.domain.Stage;
import com.cymbalvault.studio.domain.Stand;
import com.cymbalvault.studio.domain.Warmth;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Random;
import java.util.function.BiPredicate;
import java.util.function.IntBinaryOperator;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

class PlainShotComposerTest {

  private static final Stage STAGE = new Stage(0.5, 0.46, 0.8);
  private static final int ROOM = 0x606060;

  private final PlainShotComposer composer = new PlainShotComposer();
  private final byte[] scene = picture(1000, 1500, (_, _) -> ROOM);

  @Test
  void everySolidPixelOfTheCymbalIsThatOfThePhotoWhateverTheRoom() throws IOException {
    // Noise shows every kind of change.
    BufferedImage photo = read(withHole(noise(1000, 900), 510, 440));
    byte[] mask = mask(1000, 900, (x, y) -> Math.hypot(x - 510, y - 440) <= 400);
    byte[] loud = picture(800, 1000, (x, y) -> (x + y) % 2 == 0 ? 0xff00ff : 0x00ff00);
    for (byte[] room : new byte[][] {scene, loud}) {
      Result made = compose(png(photo), mask, room, STAGE, false, Stand.BOOM);
      BufferedImage picture = read(made.picture());
      BufferedImage mount = read(made.mount());
      int width = picture.getWidth();
      assertThat(width).as("never enlarged").isEqualTo(1000);
      assertThat(picture.getHeight()).isEqualTo(1250);
      int left = (int) Math.rint(510.5 - 500);
      int top = (int) Math.rint(440.5 - 575);
      int compared = 0;
      for (int y = 0; y < 1250; y++) {
        for (int x = 0; x < 1000; x++) {
          boolean metal = Math.hypot(x + left - 510, y + top - 440) <= 400;
          if (metal && mount.getRGB(x, y) >>> 24 == 0) {
            if (picture.getRGB(x, y) != photo.getRGB(x + left, y + top)) {
              assertThat(new int[] {x, y}).as("changed").isEmpty();
            }
            compared++;
          }
        }
      }
      // Everything but the little that felt and wing nut cover.
      assertThat(compared).isGreaterThan(495_000);
    }
  }

  @Test
  void theCymbalAndItsRoomFitTogetherAgain() throws IOException {
    byte[] photo = withHole(noise(1000, 1000), 500, 500);
    byte[] mask = mask(1000, 1000, (x, y) -> Math.hypot(x - 500, y - 500) <= 400);
    Result made = compose(photo, mask, scene, STAGE, false, Stand.STRAIGHT);
    BufferedImage mount = read(made.mount());
    assertThat(mount.getWidth()).isEqualTo(1000);
    BufferedImage picture = read(made.picture());
    BufferedImage room = read(made.room());
    BufferedImage cymbal = read(made.cymbal());
    Box box = made.facts().box();
    int left = (int) Math.round(box.x() * picture.getWidth());
    int top = (int) Math.round(box.y() * picture.getHeight());
    assertThat(cymbal.getWidth()).isEqualTo((int) Math.round(box.width() * picture.getWidth()));
    for (int y = 0; y < picture.getHeight(); y += 3) {
      for (int x = 0; x < picture.getWidth(); x += 3) {
        boolean inside =
            x >= left
                && y >= top
                && x < left + cymbal.getWidth()
                && y < top + cymbal.getHeight()
                && cymbal.getRGB(x - left, y - top) >>> 24 == 255;
        int expected = inside ? cymbal.getRGB(x - left, y - top) : room.getRGB(x, y);
        int before = mount.getRGB(x, y);
        if (before >>> 24 == 255) {
          expected = before;
        }
        if (before >>> 24 == 0 || before >>> 24 == 255) {
          assertThat(picture.getRGB(x, y)).isEqualTo(expected);
        }
      }
    }
    assertThat(made.facts().checksum()).isEqualTo(Checksum.of(made.picture()));
    assertThat(made.facts().sourceChecksum()).isEqualTo(Checksum.of(photo));
    assertThat(read(made.small()).getWidth()).isEqualTo(400);
    // The same facts always give the same picture.
    assertThat(compose(photo, mask, scene, STAGE, false, Stand.STRAIGHT).picture())
        .isEqualTo(made.picture());
  }

  @Test
  void theStandHoldsTheCymbalAtItsRealHole() throws IOException {
    // Turned upwards, with the hole where the raised bell puts it.
    byte[] photo = withHole(picture(1000, 1000, (_, _) -> 0xc0a040), 500, 450);
    byte[] turned =
        mask(1000, 1000, (x, y) -> Math.hypot((x - 500) / 400.0, (y - 500) / 260.0) <= 1);
    Result with = compose(photo, turned, scene, STAGE, false, Stand.STRAIGHT);
    Result without = compose(photo, turned, scene, STAGE, false, Stand.NONE);
    assertThat(with.facts().stand()).isEqualTo(Stand.STRAIGHT);
    Scenery scenery = with.facts().scenery();
    assertThat(scenery.sight().pose().elevation()).isCloseTo(40.5, within(0.5));
    assertThat(scenery.sight().pose().towards()).isCloseTo(90, within(2.0));
    assertThat(scenery.standVersion()).isEqualTo(StandRenderer.VERSION);
    assertThat(without.facts().scenery().standVersion()).isNull();
    assertThat(without.mount()).isNull();

    BufferedImage picture = read(with.picture());
    int holeX = (int) (scenery.holeX() * picture.getWidth());
    int holeY = (int) (scenery.holeY() * picture.getHeight());
    assertThat(holeX).isCloseTo(500, within(4));
    assertThat(holeY).isCloseTo(575 - 50, within(4));
    BufferedImage mount = read(with.mount());
    assertThat(mount.getRGB(holeX, holeY) >>> 24).as("the felt covers the hole").isEqualTo(255);
    assertThat(mount.getRGB(holeX, holeY + 60) >>> 24).as("and little else").isZero();
    // The post stands below the cymbal, and nothing of it lies on the metal.
    assertThat(picture.getRGB(500, 1240) & 0xffffff).isNotEqualTo(ROOM);
    assertThat(read(without.picture()).getRGB(500, 1240) & 0xffffff).isEqualTo(ROOM);
    assertThat(picture.getRGB(500, 700) & 0xffffff).isEqualTo(0xc0a040);

    byte[] noHole = picture(1000, 1000, (_, _) -> 0xc0a040);
    Result unclear = compose(noHole, turned, scene, STAGE, false, Stand.STRAIGHT);
    assertThat(unclear.facts().stand()).isEqualTo(Stand.NONE);
    assertThat(unclear.facts().scenery().sight().pose().holeFound()).isFalse();
  }

  @Test
  void theRoomIsTurnedToTheLightOfThePhotoAndNeverTheCymbal() throws IOException {
    byte[] uneven = picture(1000, 1500, (x, _) -> x < 500 ? 0x909090 : 0x303030);
    byte[] mask = mask(1000, 1000, (x, y) -> Math.hypot(x - 500, y - 500) <= 400);
    byte[] fromRight =
        withHole(picture(1000, 1000, (x, _) -> x < 500 ? 0x806020 : 0xd0b060), 500, 500);
    byte[] fromLeft =
        withHole(picture(1000, 1000, (x, _) -> x < 500 ? 0xd0b060 : 0x806020), 500, 500);
    Result turned = compose(fromRight, mask, uneven, STAGE, false, Stand.NONE);
    assertThat(turned.facts().scenery().sight().light()).isEqualTo(Light.RIGHT);
    assertThat(turned.facts().scenery().roomTurned()).isTrue();
    assertThat(read(turned.picture()).getRGB(20, 20) & 0xffffff).isEqualTo(0x303030);
    assertThat(read(turned.picture()).getRGB(300, 700) & 0xffffff).isEqualTo(0x806020);
    Result usual = compose(fromLeft, mask, uneven, STAGE, false, Stand.NONE);
    assertThat(usual.facts().scenery().roomTurned()).isFalse();
    assertThat(read(usual.picture()).getRGB(20, 20) & 0xffffff).isEqualTo(0x909090);
    // A room of the owner's could show writing.
    Task owners =
        new Task(fromRight, mask, uneven, STAGE, false, null, 18, Stand.NONE, false, false);
    assertThat(composer.compose(owners).facts().scenery().roomTurned()).isFalse();
  }

  @Test
  void greyThingsBesideTheCymbalShowTheColourOfTheLight() {
    byte[] mask = mask(600, 600, (x, y) -> Math.hypot(x - 300, y - 300) <= 200);
    assertThat(composer.sight(picture(600, 600, (_, _) -> 0x988878), mask).warmth())
        .isEqualTo(Warmth.WARM);
    assertThat(composer.sight(picture(600, 600, (_, _) -> 0x788898), mask).warmth())
        .isEqualTo(Warmth.COOL);
    assertThat(composer.sight(picture(600, 600, (_, _) -> 0x888888), mask).warmth())
        .isEqualTo(Warmth.NEUTRAL);
    assertThat(composer.sight(picture(600, 600, (_, _) -> 0xc02010), mask).warmth())
        .as("a red carpet says nothing")
        .isEqualTo(Warmth.NEUTRAL);
  }

  @Test
  void theShadowNeverTouchesTheMetal() throws IOException {
    byte[] photo = picture(1000, 1000, (_, _) -> 0xc0a040);
    byte[] mask = mask(1000, 1000, (x, y) -> Math.hypot(x - 500, y - 500) <= 400);
    BufferedImage made = read(compose(photo, mask, scene, STAGE, false, Stand.NONE).picture());
    assertThat(made.getRGB(500, 575 + 415) & 0xff).as("below the rim").isLessThan(0x54);
    assertThat(made.getRGB(500, 575 + 399) & 0xffffff).as("at the rim").isEqualTo(0xc0a040);
  }

  @Test
  void theBellIsCutOutAndNothingIsEnlarged() throws IOException {
    BufferedImage photo = read(noise(1200, 1200));
    byte[] mask = mask(1200, 1200, (x, y) -> Math.hypot(x - 600, y - 600) <= 550);
    Result made = compose(png(photo), mask, scene, null, true, Stand.BOOM);
    BufferedImage picture = read(made.picture());
    assertThat(picture.getWidth()).isEqualTo(548);
    assertThat(made.facts().box()).isNull();
    assertThat(made.facts().stand()).isEqualTo(Stand.NONE);
    int left = 600 - 274 + 1;
    assertThat(made.room()).isNull();
    int middle = picture.getRGB(274, 342);
    boolean same = false;
    for (int dx = -1; dx <= 1; dx++) {
      for (int dy = -1; dy <= 1; dy++) {
        same |= middle == photo.getRGB(left + 273 + dx, 600 + dy);
      }
    }
    assertThat(same).isTrue();

    byte[] small = mask(1200, 1200, (x, y) -> Math.hypot(x - 600, y - 600) <= 200);
    byte[] png = png(photo);
    assertThatThrownBy(() -> compose(png, small, scene, null, true, Stand.NONE))
        .isInstanceOf(ComposingImpossibleException.class);
    byte[] tiny = mask(1200, 1200, (x, y) -> Math.hypot(x - 600, y - 600) <= 150);
    assertThatThrownBy(() -> compose(png, tiny, scene, STAGE, false, Stand.NONE))
        .isInstanceOf(ComposingImpossibleException.class);
  }

  @Test
  void largePhotosAreShrunkEvenly() throws IOException {
    byte[] photo = picture(2400, 2400, (_, _) -> 0xc0a040);
    byte[] mask = mask(2400, 2400, (x, y) -> Math.hypot(x - 1200, y - 1200) <= 1100);
    Result made = compose(photo, mask, scene, STAGE, false, Stand.HI_HAT);
    assertThat(made.facts().width()).isEqualTo(1600);
    assertThat(made.facts().height()).isEqualTo(2000);
    assertThat(made.facts().box().width()).isCloseTo(0.8, within(0.005));
    assertThat(read(made.picture()).getRGB(800, 920) & 0xffffff).isEqualTo(0xc0a040);
  }

  private Result compose(
      byte[] photo, byte[] mask, byte[] room, Stage stage, boolean bell, Stand stand) {
    return composer.compose(new Task(photo, mask, room, stage, bell, null, 18, stand, true, true));
  }

  private static byte[] withHole(byte[] photo, int x, int y) throws IOException {
    BufferedImage image = read(photo);
    Graphics2D pen = image.createGraphics();
    pen.setColor(Color.BLACK);
    pen.fillOval(x - 12, y - 12, 24, 24);
    pen.dispose();
    return png(image);
  }

  private static byte[] noise(int width, int height) {
    Random random = new Random(1);
    return picture(width, height, (_, _) -> random.nextInt(0x1000000));
  }

  private static byte[] mask(int width, int height, BiPredicate<Integer, Integer> cymbal) {
    BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_BYTE_GRAY);
    for (int y = 0; y < height; y++) {
      for (int x = 0; x < width; x++) {
        image.getRaster().setSample(x, y, 0, cymbal.test(x, y) ? 255 : 0);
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
