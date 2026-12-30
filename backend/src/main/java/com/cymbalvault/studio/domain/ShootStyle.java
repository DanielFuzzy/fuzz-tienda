package com.cymbalvault.studio.domain;

import java.util.Set;

/** The rooms a photoshoot can take place in. Their light comes from the upper left. */
public enum ShootStyle {
  DARK_PREMIUM(Set.of(Warmth.NEUTRAL, Warmth.WARM)),
  VINTAGE_STUDIO(Set.of(Warmth.WARM)),
  CLEAN_STUDIO(Set.of(Warmth.values()));

  private final Set<Warmth> suitable;

  ShootStyle(Set<Warmth> suitable) {
    this.suitable = suitable;
  }

  /** Whether the light of a photo could have come from this room. The metal is never adapted. */
  public boolean suits(Warmth warmth) {
    return suitable.contains(warmth);
  }

  /** Where nothing else fits, a plain backdrop does. */
  public static ShootStyle suggestedFor(Sight sight, Stand stand) {
    if (sight == null
        || sight.pose().fit() == Pose.Fit.POOR
        || (stand != Stand.NONE && !sight.pose().holds(stand, false))) {
      return CLEAN_STUDIO;
    }
    return switch (sight.warmth()) {
      case COOL -> CLEAN_STUDIO;
      case NEUTRAL -> DARK_PREMIUM;
      case WARM -> VINTAGE_STUDIO;
    };
  }
}
