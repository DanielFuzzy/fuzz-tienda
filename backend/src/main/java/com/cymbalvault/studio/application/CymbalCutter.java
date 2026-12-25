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
   * @param preview a small WebP of the cymbal alone, with transparency
   */
  record CutOut(Measurements measurements, byte[] mask, byte[] preview) {}

  /** False until the service has been set up. */
  boolean available();

  /** Any other exception means "try again later". */
  CutOut cut(byte[] png);
}
