package com.cymbalvault.studio.domain;

import java.util.EnumSet;
import java.util.Set;

/**
 * What was measured while cutting out. These are measurements, not somebody's opinion of how sure
 * they are.
 *
 * @param subjectShare how much of the photo the cymbal fills, from 0 to 1
 * @param rimInSight how much of the rim of a whole cymbal is visible, or null for a close-up
 * @param roundness 1 for a circle and less the more the cymbal is turned, or null for a close-up
 * @param edgeWidth how wide the transition to the background is; about 1.5 is sharp
 * @param fingerprint similar pictures differ in few bits
 */
public record Measurements(
    int width,
    int height,
    double subjectShare,
    Double rimInSight,
    Double roundness,
    boolean holeFound,
    double edgeWidth,
    long fingerprint) {

  // First values from one cymbal. They need more photos before anything may skip the review.
  private static final double NOTHING_FOUND = 0.03;
  private static final double RIM_ENOUGH = 0.85;
  private static final double TURNED = 0.93;
  private static final double SOFT = 3;
  private static final int SMALL = 1000;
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
    if (edgeWidth > SOFT) {
      found.add(Concern.SOFT_EDGE);
    }
    if (Math.max(width, height) < SMALL) {
      found.add(Concern.SMALL_PHOTO);
    }
    return found;
  }

  public boolean looksLike(Measurements other) {
    return Long.bitCount(fingerprint ^ other.fingerprint) <= SIMILAR_BITS;
  }
}
