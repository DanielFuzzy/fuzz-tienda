package com.cymbalvault.studio.application;

import com.cymbalvault.studio.domain.Placement;

/** Port to whatever puts a cymbal in front of a background. All pictures are PNG files. */
public interface PictureComposer {

  /** Trying again would give the same result. The message is shown to the owner. */
  class ComposingImpossibleException extends RuntimeException {
    public ComposingImpossibleException(String message) {
      super(message);
    }
  }

  /**
   * @param mask as large as the photo: white is cymbal, black is not
   * @param whole false for close-ups, which keep their framing and get a blurred background
   * @param placement counts only for whole cymbals
   * @param logo null for a picture without one
   */
  record Task(
      byte[] photo,
      byte[] mask,
      boolean whole,
      byte[] background,
      Placement placement,
      byte[] logo) {}

  /** Never changes or enlarges the cymbal beyond shrinking it evenly. */
  byte[] compose(Task task);

  /**
   * The cymbal alone on a transparent ground, from rim to rim in the middle of a square. Its
   * colours stay as they are.
   */
  byte[] face(byte[] photo, byte[] mask);

  /** The middle of a picture as a square of the size that finished pictures have. */
  byte[] background(byte[] picture);
}
