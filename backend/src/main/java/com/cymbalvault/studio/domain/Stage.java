package com.cymbalvault.studio.domain;

/**
 * Where a cymbal goes in the portrait picture of a photoshoot. All pictures are four parts wide and
 * five parts high.
 *
 * @param x middle of what was cut out, as a share of the width
 * @param y the same from the top, as a share of the height
 * @param size diameter as a share of the width
 */
public record Stage(double x, double y, double size) {

  public static final double HEIGHT = 1.25;

  private static final double LARGEST = 0.92;
  private static final double LARGEST_INCHES = 24;
  private static final double UNKNOWN_INCHES = 18;
  private static final double SMALLEST = 0.42;

  /**
   * Larger cymbals always look larger. The differences are smaller than in reality, because a
   * splash at its true size next to a ride would hardly be seen on a phone.
   */
  public static Stage of(Subject subject) {
    double size = LARGEST * Math.pow(inches(subject) / LARGEST_INCHES, 0.6);
    // A pair is wider than one cymbal.
    size = Math.min(size, LARGEST / Math.max(1, subject.width()));
    size = Math.min(size, 0.8 * HEIGHT / Math.max(1, subject.height()));
    return new Stage(0.5, 0.46, Math.clamp(size, SMALLEST, LARGEST));
  }

  /** A little higher, so that more of the stand is seen. */
  public static Stage forPlaying(Subject subject) {
    Stage usual = of(subject);
    return new Stage(usual.x(), 0.42, usual.size());
  }

  public static double inches(Subject subject) {
    return subject.diameterInches() == null
        ? UNKNOWN_INCHES
        : subject.diameterInches().doubleValue();
  }
}
