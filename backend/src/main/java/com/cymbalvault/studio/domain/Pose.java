package com.cymbalvault.studio.domain;

/**
 * How a real cymbal lies in its photo, worked out from its outline and its hole. Nothing is ever
 * turned to fit: the room and the stand follow the photo.
 *
 * <p>Lengths are in diameters of the rim, from the middle of the rim. x goes right, y goes down.
 *
 * @param roundness short axis of the rim compared to the long one: 1 is seen straight on
 * @param towards where the cymbal faces in the picture, in degrees: 90 is up, 0 is right
 * @param holeX where the mounting hole is
 * @param holeY the same from top to bottom
 * @param holeFound false when it was not found and had to be assumed
 */
public record Pose(
    double roundness, double towards, double holeX, double holeY, boolean holeFound) {

  /** How far a camera at a drum kit looks down. The rooms are seen like this too. */
  public static final double CAMERA_DOWN = 14;

  /** A drummer sees the playing surface at about 40 degrees. Above this it looks like a disc. */
  private static final double PLAYING = 57;

  /** Below this, hardly any of the surface can be seen. */
  private static final double TOO_FLAT = 20;

  private static final double FROM_THE_FRONT = 76;

  private static final double FLAT = 45;

  /** A stand can tilt a cymbal by a lot, but not until it faces the floor. */
  private static final double STEEPEST = 78;

  /** What the angle of a photo is worth in a scene that shows how a cymbal is played. */
  public enum Fit {
    PLAYING,
    /** Turned a little. It works, but another photo would look better. */
    CLOSE,
    /** Seen almost straight on, from the edge, or from below. */
    POOR
  }

  /** From 90, straight above the cymbal, down to 0, level with it. */
  public double elevation() {
    return elevation(roundness);
  }

  public static double elevation(double roundness) {
    return Math.toDegrees(Math.asin(Math.clamp(roundness, 0, 1)));
  }

  /** Where its axis points: right, up, and towards the camera. The length is 1. */
  public double[] axis() {
    double across = Math.sqrt(1 - Math.min(1, roundness * roundness));
    double angle = Math.toRadians(towards);
    return new double[] {
      across * Math.cos(angle), across * Math.sin(angle), Math.min(1, roundness)
    };
  }

  /** By how much a stand has to tilt it, in degrees. */
  public double tilt() {
    double[] axis = axis();
    double down = Math.toRadians(CAMERA_DOWN);
    double upright = axis[1] * Math.cos(down) + axis[2] * Math.sin(down);
    return Math.toDegrees(Math.acos(Math.clamp(upright, -1, 1)));
  }

  /**
   * Whether a stand can be shown where it belongs. Without knowing where the hole is, it could only
   * be put somewhere near it.
   *
   * @param plain whether the room is only a backdrop, which looks the same from above
   */
  public boolean holds(Stand stand, boolean plain) {
    return switch (stand) {
      case NONE -> false;
      // They lie flat, so a steep view is one from above and doesn't fit a room seen from the side.
      case HI_HAT -> holeFound && (plain || tilt() <= FLAT);
      case STRAIGHT, BOOM -> holeFound && canStand();
    };
  }

  public boolean canStand() {
    return tilt() <= STEEPEST;
  }

  public Fit fit() {
    double elevation = elevation();
    if (elevation > FROM_THE_FRONT || elevation < TOO_FLAT || !canStand()) {
      return Fit.POOR;
    }
    return elevation <= PLAYING ? Fit.PLAYING : Fit.CLOSE;
  }
}
