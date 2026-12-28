package com.cymbalvault.media.infrastructure;

import com.cymbalvault.media.application.CodeReader;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.BinaryBitmap;
import com.google.zxing.DecodeHintType;
import com.google.zxing.LuminanceSource;
import com.google.zxing.PlanarYUVLuminanceSource;
import com.google.zxing.ReaderException;
import com.google.zxing.Result;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.multi.qrcode.QRCodeMultiReader;
import com.google.zxing.qrcode.QRCodeReader;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.imageio.ImageIO;
import org.springframework.stereotype.Component;

/**
 * A label is small in a photo of a whole cymbal, and the hammering around it looks like code to a
 * decoder. So it looks at the whole picture and then at overlapping parts of it (ADR 0036).
 */
@Component
class ZxingCodeReader implements CodeReader {

  private static final int PART = 1000;
  private static final int MAX_CODES = 10;

  /** As the scanner in the browser reads them. Labels in other encodings have no exact text. */
  private static final Map<DecodeHintType, ?> HINTS =
      Map.of(
          DecodeHintType.TRY_HARDER,
          true,
          DecodeHintType.POSSIBLE_FORMATS,
          List.of(BarcodeFormat.QR_CODE),
          DecodeHintType.CHARACTER_SET,
          "UTF-8");

  @Override
  public List<String> read(byte[] png) {
    LuminanceSource picture = brightness(png);
    Set<String> found = new LinkedHashSet<>();
    readOne(picture, found);
    int width = Math.min(PART, picture.getWidth());
    int height = Math.min(PART, picture.getHeight());
    for (int top : starts(picture.getHeight(), height)) {
      for (int left : starts(picture.getWidth(), width)) {
        LuminanceSource part = picture.crop(left, top, width, height);
        readAll(part, found);
        readOne(part, found);
      }
    }
    return found.stream().limit(MAX_CODES).toList();
  }

  /** Neighbours share half of their area, so that a label on a seam is whole in one of them. */
  private static int[] starts(int length, int part) {
    int steps = Math.ceilDiv(2 * (length - part), part);
    int[] starts = new int[steps + 1];
    for (int i = 0; i <= steps; i++) {
      starts[i] = Math.min(i * part / 2, length - part);
    }
    return starts;
  }

  private static void readOne(LuminanceSource source, Set<String> found) {
    try {
      add(new QRCodeReader().decode(bitmap(source), HINTS), found);
    } catch (ReaderException _) {
      // Nothing there.
    }
  }

  private static void readAll(LuminanceSource source, Set<String> found) {
    try {
      for (Result each : new QRCodeMultiReader().decodeMultiple(bitmap(source), HINTS)) {
        add(each, found);
      }
    } catch (ReaderException _) {
      // Nothing there.
    }
  }

  private static void add(Result result, Set<String> found) {
    String text = result.getText();
    // U+FFFD stands for bytes that are no text, and NUL can't be stored.
    if (text != null && !text.isEmpty() && text.indexOf('\uFFFD') < 0 && text.indexOf('\0') < 0) {
      found.add(text);
    }
  }

  private static BinaryBitmap bitmap(LuminanceSource source) {
    return new BinaryBitmap(new HybridBinarizer(source));
  }

  private static LuminanceSource brightness(byte[] png) {
    BufferedImage image;
    try {
      image = ImageIO.read(new ByteArrayInputStream(png));
    } catch (IOException exception) {
      throw new UncheckedIOException(exception);
    }
    if (image == null) {
      throw new IllegalArgumentException("This is not a picture");
    }
    int width = image.getWidth();
    int height = image.getHeight();
    byte[] grey = new byte[width * height];
    int[] row = new int[width];
    for (int y = 0; y < height; y++) {
      image.getRGB(0, y, width, 1, row, 0, width);
      for (int x = 0; x < width; x++) {
        int rgb = row[x];
        int alpha = rgb >>> 24;
        int light = ((rgb >> 16 & 255) * 77 + (rgb >> 8 & 255) * 150 + (rgb & 255) * 29) >> 8;
        // What is transparent counts as white paper.
        grey[y * width + x] = (byte) ((light * alpha + 255 * (255 - alpha)) / 255);
      }
    }
    return new PlanarYUVLuminanceSource(grey, width, height, 0, 0, width, height, false);
  }
}
