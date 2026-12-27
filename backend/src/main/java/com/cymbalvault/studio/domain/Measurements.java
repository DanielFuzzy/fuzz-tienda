package com.cymbalvault.studio.domain;

import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;

/**
 * What was measured while cutting out. These are measurements, not somebody's opinion of how sure
 * they are.
 *
 * @param subjectShare how much of the photo the cymbal fills, from 0 to 1
 * @param rimInSight how much of the rim of a whole cymbal is visible, or null for a close-up. For a
 *     pair, what the other cymbal hides doesn't count
 * @param roundness 1 for a circle and less the more the cymbal is turned, or null for a close-up
 * @param edgeWidth how wide the transition to the background is; about 1.5 is sharp
 * @param fingerprint similar pictures differ in few bits
 * @param extent null for photos that were cut out before it was measured
 */
public record Measurements(
    int width,
    int height,
    double subjectShare,
    Double rimInSight,
    Double roundness,
    boolean holeFound,
    double edgeWidth,
    long fingerprint,
    Extent extent) {

  /**
   * How large things are in the photo, in pixels.
   *
   * @param rimDiameter the long axis of the rim, which is the diameter however the cymbal is
   *     turned. That of the front one for a pair, and null for a close-up
   * @param width of everything that was cut out
   * @param height the same from top to bottom
   * @param brightness of the metal in the middle, from 0 to 1, or null if there is none
   * @param sizeRatio diameter of the back cymbal of a pair compared to the front one, or null
   * @param leftOut how much of what was found lay outside the rim and was cut away, from 0 to 1
   */
  public record Extent(
      Double rimDiameter,
      int width,
      int height,
      Double brightness,
      Double sizeRatio,
      Double leftOut) {}

  // First values from one cymbal. They need more photos before anything may skip the review.
  private static final double NOTHING_FOUND = 0.03;
  private static final double RIM_ENOUGH = 0.85;
  private static final double TURNED = 0.93;
  private static final double SOFT = 3;
  private static final int SMALL = 1000;
  private static final double DARK = 0.15;
  private static final double MUCH = 0.15;
  private static final double SAME_SIZE = 0.04;
  private static final int SIMILAR_BITS = 6;

  public boolean nothingFound() {
    return subjectShare < NOTHING_FOUND;
  }

  public boolean whole() {
    return rimInSight != null;
  }

  /** Front and back can't be told apart by measuring, and neither can close-ups. */
  public StudioView suggestedView() {
    return whole() && roundness < TURNED ? StudioView.ISOMETRIC : null;
  }

  public Set<Concern> concerns() {
    Set<Concern> found = EnumSet.noneOf(Concern.class);
    if (whole() && rimInSight < RIM_ENOUGH) {
      found.add(Concern.RIM_PARTLY_HIDDEN);
    }
    if (whole() && !holeFound) {
      found.add(Concern.HOLE_NOT_FOUND);
    }
    if (extent != null && extent.leftOut() != null && extent.leftOut() > MUCH) {
      found.add(Concern.MUCH_LEFT_OUT);
    }
    if (edgeWidth > SOFT) {
      found.add(Concern.SOFT_EDGE);
    }
    if (Math.max(width, height) < SMALL) {
      found.add(Concern.SMALL_PHOTO);
    }
    if (extent != null && extent.brightness() != null && extent.brightness() < DARK) {
      found.add(Concern.DARK_PHOTO);
    }
    if (extent != null
        && extent.sizeRatio() != null
        && Math.abs(extent.sizeRatio() - 1) > SAME_SIZE) {
      found.add(Concern.PAIR_SIZES_DIFFER);
    }
    return found;
  }

  /**
   * Whether the outline of one whole cymbal, seen straight on, is beyond doubt. A hole that wasn't
   * found shows a little of the old background, but doesn't make the outline wrong.
   */
  public boolean clearlyRound() {
    Set<Concern> doubts =
        EnumSet.of(Concern.RIM_PARTLY_HIDDEN, Concern.MUCH_LEFT_OUT, Concern.SOFT_EDGE);
    return whole() && roundness >= TURNED && Collections.disjoint(concerns(), doubts);
  }

  public boolean looksLike(Measurements other) {
    return Long.bitCount(fingerprint ^ other.fingerprint) <= SIMILAR_BITS;
  }
}
