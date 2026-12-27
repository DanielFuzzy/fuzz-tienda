package com.cymbalvault.media.api;

import java.util.Optional;
import java.util.UUID;

/** Lets another module make new pictures of a cymbal out of the photos that are already there. */
public interface StudioPictures {

  /** A finished photo of a registered cymbal that a studio picture can be made from. */
  record Source(UUID mediaId, UUID cymbalId, String fileName) {}

  /** Empty for unknown and removed files, and for everything that is no photo of a cymbal. */
  Optional<Source> source(UUID mediaId);

  /**
   * The photo that represents a cymbal, or the one that its main studio picture was made from.
   * Without a choice, the first finished photo.
   */
  Optional<Source> mainPhoto(UUID cymbalId);

  /**
   * The original as a PNG: upright, in sRGB, without location, and shrunk if it is larger than the
   * given size. Otherwise its pixels are untouched.
   */
  byte[] workingPicture(UUID mediaId, int maxPixels);

  /** The same picture as a much smaller WebP. Transparency stays. */
  byte[] webp(byte[] png);

  /** Keeps a file that belongs to the work on a photo. Saving it again replaces it. */
  void keepWorkFile(UUID sourceId, UUID workId, String name, byte[] content, String contentType);

  byte[] readWorkFile(UUID sourceId, UUID workId, String name);

  /** A short-lived link to such a file. It is a secret: never log it. */
  String linkToWorkFile(UUID sourceId, UUID workId, String name);

  /**
   * Turns an uploaded picture into an upright sRGB PNG, shrunk to the given size if it is larger.
   * Transparency stays. Refuses everything that is no usable picture.
   */
  byte[] prepare(byte[] upload, int maxPixels);

  /** Keeps a PNG that is used for many cymbals, such as a background. It is never overwritten. */
  void keepSharedFile(UUID id, byte[] png);

  byte[] readSharedFile(UUID id);

  /** A short-lived link to such a file. It is a secret: never log it. */
  String linkToSharedFile(UUID id);

  /**
   * Stores a finished picture beside its source and prepares it like any other picture. The source
   * and the main picture stay as they are.
   *
   * @param newId chosen by the caller, so that repeating a call does not make a second picture
   * @param png the finished picture without any loss
   */
  void add(UUID newId, UUID sourceId, String fileName, byte[] png);
}
