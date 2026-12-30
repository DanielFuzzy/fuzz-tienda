package com.cymbalvault.studio.domain;

import java.time.Instant;
import java.util.UUID;

/**
 * One version of one picture of a photoshoot. Making it again adds another version.
 *
 * @param number counts the versions for the same role
 * @param photoId the photo in the studio that it shows, or null when there is none
 * @param made null until there is a picture
 * @param published whether visitors see it now
 */
public record Shot(
    UUID id,
    ShotRole role,
    int number,
    UUID photoId,
    ShotStatus status,
    String failure,
    Made made,
    Instant createdAt,
    Instant decidedAt,
    String decidedBy,
    boolean published) {

  /**
   * How the picture came about.
   *
   * @param checksum SHA-256 of the lossless picture
   * @param sourceChecksum SHA-256 of the pixels the cymbal was taken from
   * @param stand what is really in the picture, which is none where it would look wrong
   * @param box where the whole cymbal is, or null for close-ups
   * @param process version of the arithmetic
   * @param maskChecksum SHA-256 of the outline, or null for older pictures
   * @param scenery null for close-ups and older pictures
   */
  public record Made(
      int width,
      int height,
      long bytes,
      String checksum,
      String sourceChecksum,
      Stand stand,
      Box box,
      int process,
      String maskChecksum,
      Scenery scenery) {}

  /**
   * How the room and the stand were matched to the photo.
   *
   * @param sight null for pictures from before it was measured
   * @param holeX where the mounting hole is, as a share of the picture
   * @param rimX the same for the middle of the rim
   * @param rimDiameter its long axis, as a share of the width
   * @param roomTurned whether left and right of the room were swapped
   * @param standVersion version of the drawn stand, or null when there is none
   */
  public record Scenery(
      Sight sight,
      double holeX,
      double holeY,
      double rimX,
      double rimY,
      double rimDiameter,
      boolean roomTurned,
      Integer standVersion) {}

  /** Shares of the picture, from its upper left corner. */
  public record Box(double x, double y, double width, double height) {}

  static Shot planned(ShotRole role, UUID photoId, Instant now) {
    return new Shot(
        UUID.randomUUID(),
        role,
        1,
        photoId,
        photoId == null ? ShotStatus.NOT_AVAILABLE : ShotStatus.PLANNED,
        null,
        null,
        now,
        null,
        null,
        false);
  }

  Shot next(UUID photo, Instant now) {
    return new Shot(
        UUID.randomUUID(),
        role,
        number + 1,
        photo,
        ShotStatus.GENERATING,
        null,
        null,
        now,
        null,
        null,
        false);
  }

  Shot in(ShotStatus next, String reason) {
    return new Shot(
        id, role, number, photoId, next, reason, made, createdAt, decidedAt, decidedBy, published);
  }

  Shot finished(Made facts) {
    return new Shot(
        id,
        role,
        number,
        photoId,
        ShotStatus.REVIEW,
        null,
        facts,
        createdAt,
        decidedAt,
        decidedBy,
        published);
  }

  Shot decided(ShotStatus next, String by, Instant now) {
    return new Shot(
        id,
        role,
        number,
        photoId,
        next,
        null,
        made,
        createdAt,
        now,
        by,
        published && next == ShotStatus.APPROVED);
  }

  Shot shown(boolean toVisitors) {
    return new Shot(
        id,
        role,
        number,
        photoId,
        status,
        failure,
        made,
        createdAt,
        decidedAt,
        decidedBy,
        toVisitors);
  }
}
