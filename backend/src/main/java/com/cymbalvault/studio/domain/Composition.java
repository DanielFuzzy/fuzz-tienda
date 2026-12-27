package com.cymbalvault.studio.domain;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * One finished picture and everything it was made with. It never changes, so the same picture can
 * be made again at any time, even after its background was set up differently.
 *
 * @param id becomes the id of the picture in the collection once it is approved
 * @param seed what the small differences were drawn from
 * @param trueToSize false when the background has no scale or the diameter is unknown. The cymbal
 *     then has the same size as every other one
 */
public record Composition(
    UUID id,
    UUID photoId,
    UUID backgroundId,
    Optional<UUID> logoId,
    Layout layout,
    long seed,
    boolean trueToSize,
    Instant createdAt) {

  /**
   * Where things go. All but the rotation are shares of the finished picture or of the background.
   *
   * @param x centre of what was cut out
   * @param y the same from the top
   * @param size diameter of the cymbal, of the front one for a pair
   * @param rotation degrees clockwise
   * @param cropLeft what is left out of the background at the left
   * @param cropTop the same at the top
   * @param cropSide how much of the background is used
   */
  public record Layout(
      double x,
      double y,
      double size,
      double rotation,
      double cropLeft,
      double cropTop,
      double cropSide,
      Light light) {}
}
