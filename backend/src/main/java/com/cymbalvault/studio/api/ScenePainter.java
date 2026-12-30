package com.cymbalvault.studio.api;

/**
 * Paints empty rooms for photoshoots. It is told about a room and nothing else: no photo of a
 * cymbal ever gets there. Implemented by the module that knows a provider who can paint.
 */
public interface ScenePainter {

  /** Trying again would not help. The message is shown to the owner. */
  class PaintingImpossibleException extends RuntimeException {
    public PaintingImpossibleException(String message) {
      super(message);
    }
  }

  /**
   * @param picture a picture file in portrait format
   * @param generationId how the provider calls this answer, or null
   * @param tokens what was used, or null when the provider doesn't say
   */
  record Painted(byte[] picture, String model, String generationId, Long tokens) {}

  /** False until an account has been set up. */
  boolean available();

  String provider();

  String model();

  /** Any other exception means "try again later". */
  Painted paint(String description);
}
