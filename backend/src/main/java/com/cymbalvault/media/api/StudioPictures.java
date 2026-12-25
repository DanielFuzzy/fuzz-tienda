package com.cymbalvault.media.api;

import java.nio.file.Path;
import java.util.Optional;
import java.util.UUID;

/** Lets another module make new pictures of a cymbal out of the photos that are already there. */
public interface StudioPictures {

  /** An uploaded photo of a registered cymbal that a studio picture can be made from. */
  record Source(UUID mediaId, UUID cymbalId, String fileName) {}

  /** Empty for unknown and removed files, and for everything that is no photo of a cymbal. */
  Optional<Source> source(UUID mediaId);

  /** Copies the original as it was uploaded, with everything the camera wrote into it. */
  void copyOriginal(UUID mediaId, Path target);

  /**
   * Stores a finished picture beside its source and prepares it like any other picture. The source
   * and the main picture stay as they are.
   *
   * @param newId chosen by the caller, so that repeating a call does not make a second picture
   * @param png the finished picture without any loss
   */
  void add(UUID newId, UUID sourceId, String fileName, byte[] png);
}
