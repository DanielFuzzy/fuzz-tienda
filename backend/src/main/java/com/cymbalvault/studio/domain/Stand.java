package com.cymbalvault.studio.domain;

import java.util.Set;

/** What seems to hold the cymbal. It is drawn for each picture, at the angle of its photo. */
public enum Stand {
  STRAIGHT,
  BOOM,
  HI_HAT,
  NONE;

  private static final Set<String> ON_A_BOOM = Set.of("CRASH", "CHINA", "SPLASH", "EFFECTS");
  private static final Set<String> STRAIGHT_UP = Set.of("RIDE", "CRASH_RIDE", "BELL");

  /** Gongs and everything unusual hang or stand in ways of their own, so nothing is shown. */
  public static Stand usualFor(String cymbalType) {
    if ("HI_HAT".equals(cymbalType)) {
      return HI_HAT;
    }
    if (ON_A_BOOM.contains(cymbalType)) {
      return BOOM;
    }
    return STRAIGHT_UP.contains(cymbalType) ? STRAIGHT : NONE;
  }
}
