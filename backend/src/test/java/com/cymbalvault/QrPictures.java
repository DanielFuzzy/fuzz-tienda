package com.cymbalvault;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.WriterException;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Map;
import java.util.Random;
import javax.imageio.ImageIO;

/** Draws the back of a cymbal with stickers on it. */
public final class QrPictures {

  private QrPictures() {}

  /** Small and quick, with the stickers side by side. */
  public static byte[] back(String... codes) {
    return draw(320 * Math.max(1, codes.length), 320, 200, 0, codes);
  }

  /**
   * @param sticker side of each sticker in pixels
   * @param degrees how far each is turned
   */
  public static byte[] draw(int width, int height, int sticker, double degrees, String... codes) {
    BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
    Graphics2D pen = image.createGraphics();
    pen.setRenderingHint(
        RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
    pen.setColor(new Color(0x8A7A55));
    pen.fillRect(0, 0, width, height);
    // Grooves and hammering.
    Random random = new Random(7);
    for (int i = 0; i < width * height / 900; i++) {
      pen.setColor(random.nextBoolean() ? new Color(0xB59B62) : new Color(0x5E5136));
      pen.drawOval(random.nextInt(width), random.nextInt(height), 14, 9);
    }
    for (int i = 0; i < codes.length; i++) {
      Graphics2D there = (Graphics2D) pen.create();
      there.translate(width * (2 * i + 1) / (2 * codes.length), height / 2);
      there.rotate(Math.toRadians(degrees));
      there.drawImage(code(codes[i]), -sticker / 2, -sticker / 2, sticker, sticker, null);
      there.dispose();
    }
    pen.dispose();
    return png(image);
  }

  public static byte[] png(BufferedImage image) {
    try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
      ImageIO.write(image, "png", out);
      return out.toByteArray();
    } catch (IOException exception) {
      throw new UncheckedIOException(exception);
    }
  }

  private static BufferedImage code(String text) {
    try {
      BitMatrix matrix =
          new QRCodeWriter()
              .encode(
                  text,
                  BarcodeFormat.QR_CODE,
                  400,
                  400,
                  Map.of(
                      EncodeHintType.ERROR_CORRECTION,
                      ErrorCorrectionLevel.Q,
                      EncodeHintType.CHARACTER_SET,
                      "UTF-8"));
      BufferedImage image = new BufferedImage(400, 400, BufferedImage.TYPE_INT_RGB);
      for (int y = 0; y < 400; y++) {
        for (int x = 0; x < 400; x++) {
          image.setRGB(x, y, matrix.get(x, y) ? 0x000000 : 0xFFFFFF);
        }
      }
      return image;
    } catch (WriterException exception) {
      throw new IllegalArgumentException(exception);
    }
  }
}
