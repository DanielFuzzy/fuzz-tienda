package com.cymbalvault.media.application;

import com.cymbalvault.media.domain.Variant;
import java.nio.file.Path;
import java.time.LocalDate;

/**
 * Port to the image library. "Upright" follows what the camera wrote into the file. A picture that
 * is "turned" is turned by another 180 degrees, and never mirrored.
 */
public interface PictureOptimizer {

  /** The picture itself is damaged or too large. Trying again would not help. */
  class UnusablePictureException extends RuntimeException {
    public UnusablePictureException(String message) {
      super(message);
    }
  }

  record Rendition(byte[] webp, int width, int height) {}

  /** What the camera wrote into the file. Either can be null. */
  record Facts(LocalDate takenOn, Integer orientation) {}

  /** Checks that the picture can be handled. */
  Facts inspect(Path original);

  /**
   * Makes an upright sRGB PNG without metadata. Apart from shrinking to the given size, nothing is
   * lost.
   */
  byte[] losslessCopy(Path original, boolean turned, int maxPixels);

  /** Makes an upright sRGB JPEG without metadata, for programs that can't read WebP. */
  byte[] jpegCopy(Path original, boolean turned, int maxPixels);

  /** Makes an upright sRGB version without metadata, and reads it back to be sure it is sound. */
  Rendition render(Path original, boolean turned, Variant variant);
}
