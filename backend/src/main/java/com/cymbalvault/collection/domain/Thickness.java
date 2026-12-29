package com.cymbalvault.collection.domain;

import java.util.Locale;
import java.util.regex.Pattern;

/** How makers grade the thickness of their cymbals, compared with a medium one. */
public enum Thickness {
  // The longer names come first, or "medium thin" would be found as "medium".
  EXTRA_THIN(0.80, "extra[ -]thin|paper[ -]thin"),
  MEDIUM_THIN(0.94, "medium[ -]thin"),
  MEDIUM_HEAVY(1.10, "medium[ -]heavy"),
  THIN(0.87, "thin"),
  HEAVY(1.20, "heavy|power|rock"),
  MEDIUM(1.00, "medium");

  private final double factor;
  private final Pattern words;

  Thickness(double factor, String words) {
    this.factor = factor;
    this.words = Pattern.compile("\\b(" + words + ")\\b");
  }

  double factor() {
    return factor;
  }

  /** The one that the name of a model tells, as in "Medium Thin Crash", or null. */
  static Thickness in(String name) {
    String lower = name.toLowerCase(Locale.ROOT);
    for (Thickness each : values()) {
      if (each.words.matcher(lower).find()) {
        return each;
      }
    }
    return null;
  }
}
