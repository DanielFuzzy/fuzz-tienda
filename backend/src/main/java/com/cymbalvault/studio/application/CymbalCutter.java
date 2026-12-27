package com.cymbalvault.studio.application;

import com.cymbalvault.studio.domain.Measurements;

/** Port to whatever separates a cymbal from its surroundings. */
public interface CymbalCutter {

  /** Trying again would not help. The message is shown to the owner. */
  class CuttingImpossibleException extends RuntimeException {
    public CuttingImpossibleException(String message) {
      super(message);
    }
  }

  /**
   * @param mask a grey PNG as large as the photo: white is cymbal, black is not
   * @param parts for a pair which visible pixels belong to the front (255) and the back (128)
   *     cymbal, or null if that is not clear. What is hidden stays hidden
   * @param preview a small WebP of the cymbal alone, with transparency
   */
  record CutOut(Measurements measurements, byte[] mask, byte[] parts, byte[] preview) {}

  /** False until the service has been set up. */
  boolean available();

  /**
   * Any other exception means "try again later".
   *
   * @param pair whether to expect two hi-hats that overlap instead of one cymbal
   */
  CutOut cut(byte[] png, boolean pair);
}
