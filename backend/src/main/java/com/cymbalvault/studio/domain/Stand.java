package com.cymbalvault.studio.domain;

import java.util.Set;

/**
 * What seems to hold the cymbal. The pictures are drawn by tools/stands and stand behind the
 * cymbal, never in front of it.
 */
public enum Stand {
  STRAIGHT("stand-straight.png"),
  BOOM("stand-boom.png"),
  HI_HAT("stand-hi-hat.png"),
  NONE(null);

  /** Pixels of the pictures in one inch, and where in them the middle of the cymbal is. */
  public static final int PER_INCH = 60;

  public static final int MIDDLE_X = 360;
  public static final int MIDDLE_Y = 120;

  private static final Set<String> ON_A_BOOM = Set.of("CRASH", "CHINA", "SPLASH", "EFFECTS");
  private static final Set<String> STRAIGHT_UP = Set.of("RIDE", "CRASH_RIDE", "BELL");

  private final String file;

  Stand(String file) {
    this.file = file;
  }

  /** Null for {@link #NONE}. */
  public String file() {
    return file;
  }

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
