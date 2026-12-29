package com.cymbalvault.media.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cymbalvault.QrPictures;
import java.awt.image.BufferedImage;
import java.awt.image.ConvolveOp;
import java.awt.image.Kernel;
import java.io.ByteArrayInputStream;
import java.util.Arrays;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ZxingCodeReaderTest {

  private static final String TAG = "FT-0123456789ABCDEF";

  private final ZxingCodeReader reader = new ZxingCodeReader();

  /** A sticker of 25 mm on the back of a cymbal of 18 inches, as a phone pictures it. */
  @ParameterizedTest
  @ValueSource(doubles = {0, 31, 90, 200})
  void findsASmallStickerInALargePhoto(double degrees) {
    assertThat(reader.read(QrPictures.draw(3024, 4032, 150, degrees, TAG))).containsExactly(TAG);
  }

  @Test
  void findsAllCodesAndKeepsTheirExactText() {
    String[] codes = {" FT-1 ", "https://tags.example/t/0042?x=1", "Ñandú 1\n"};
    assertThat(reader.read(QrPictures.draw(2400, 900, 260, 8, codes)))
        .containsExactlyInAnyOrder(codes);
  }

  @Test
  void findsNothingWhereNothingCanBeRead() throws Exception {
    assertThat(reader.read(QrPictures.draw(1600, 1200, 1, 0))).isEmpty();
    assertThat(reader.read(QrPictures.draw(40, 30, 1, 0))).isEmpty();

    BufferedImage sharp =
        ImageIO.read(new ByteArrayInputStream(QrPictures.draw(600, 600, 120, 0, TAG)));
    float[] weights = new float[21 * 21];
    Arrays.fill(weights, 1f / weights.length);
    BufferedImage blurred = new ConvolveOp(new Kernel(21, 21, weights)).filter(sharp, null);
    assertThat(reader.read(QrPictures.png(blurred))).isEmpty();
  }

  @Test
  void refusesWhatIsNoPicture() {
    assertThatThrownBy(() -> reader.read(new byte[] {1, 2, 3}))
        .isInstanceOf(IllegalArgumentException.class);
  }
}
