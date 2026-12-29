package com.cymbalvault.media.api;

/**
 * Tells whether a photo of a cymbal is upside down, by the writing on the cymbal. Implemented by
 * the module that knows a provider who can read pictures.
 */
public interface OrientationJudge {

  /**
   * @param turned whether the turned picture is the upright one, or null when that can't be told
   */
  record Judgement(Boolean turned, Certainty certainty) {}

  boolean available();

  /**
   * Fails when there is no answer.
   *
   * @param asItIs a JPEG, already upright as far as the camera knew
   * @param halfTurned the same photo, turned by 180 degrees
   */
  Judgement judge(byte[] asItIs, byte[] halfTurned);
}
