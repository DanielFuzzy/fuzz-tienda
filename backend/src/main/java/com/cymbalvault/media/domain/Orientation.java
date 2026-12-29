package com.cymbalvault.media.domain;

import com.cymbalvault.media.api.Certainty;

/**
 * Which way up a photo is shown, beyond what the camera wrote into the file. The original is never
 * turned, only what is made from it.
 *
 * @param turned whether it is turned by 180 degrees
 * @param certainty of the automatic answer, or null without one
 * @param method version of the way in which the automatic answer was found, or null without one
 * @param inFile what the camera wrote, from 1 to 8 as defined by EXIF, or null when it wrote
 *     nothing
 */
public record Orientation(
    Status status, boolean turned, Certainty certainty, Integer method, Integer inFile) {

  public enum Status {
    /** Nobody has looked, as for everything that is no photo of a cymbal. */
    UNCHECKED,
    AUTOMATIC,
    /** The owner should look at it. It is shown as it is. */
    UNCERTAIN,
    /** The owner has decided. */
    CONFIRMED
  }

  public static final Orientation UNCHECKED =
      new Orientation(Status.UNCHECKED, false, null, null, null);

  /** Only a certain answer turns a photo. */
  static Orientation judged(Boolean turned, Certainty certainty, int method) {
    boolean certain = turned != null && certainty == Certainty.HIGH;
    return new Orientation(
        certain ? Status.AUTOMATIC : Status.UNCERTAIN, certain && turned, certainty, method, null);
  }

  Orientation confirmed(boolean nowTurned) {
    return new Orientation(Status.CONFIRMED, nowTurned, certainty, method, inFile);
  }

  Orientation withInFile(Integer found) {
    return new Orientation(status, turned, certainty, method, found);
  }
}
