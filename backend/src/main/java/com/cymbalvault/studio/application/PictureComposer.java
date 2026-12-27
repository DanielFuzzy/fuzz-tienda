package com.cymbalvault.studio.application;

import com.cymbalvault.studio.domain.Composition.Layout;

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
   * @param layout only its background and light count for close-ups
   * @param rimDiameter in pixels of the photo, or null for everything from side to side
   * @param logo null for a picture without one
   */
  record Task(
      byte[] photo,
      byte[] mask,
      boolean whole,
      byte[] background,
      Layout layout,
      Double rimDiameter,
      byte[] logo) {}

  /** Never does more to the cymbal than shrinking it evenly and, if asked for, turning it. */
  byte[] compose(Task task);

  /**
   * The cymbal alone on a transparent ground, from rim to rim in the middle of a square. Its
   * colours stay as they are.
   */
  byte[] face(byte[] photo, byte[] mask);

  /** The middle of a picture as a square, as large as finished pictures or a little larger. */
  byte[] background(byte[] picture);
}
