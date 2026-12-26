package com.cymbalvault.sales.domain;

import java.util.Set;

/** The conditions that Facebook Marketplace knows. */
public enum SaleCondition {
  NEW,
  LIKE_NEW,
  GOOD,
  FAIR;

  private static final Set<String> SERIOUS = Set.of("CRACK", "KEYHOLE", "EDGE_DAMAGE", "WARP");

  /**
   * A careful suggestion: never "new", and never better than the recorded damage allows. Null for a
   * grade that is not known.
   */
  public static SaleCondition suggest(String grade, Set<String> damage) {
    if (grade == null) {
      return null;
    }
    if (damage.stream().anyMatch(SERIOUS::contains)) {
      return FAIR;
    }
    return switch (grade) {
      case "MINT", "EXCELLENT" -> damage.isEmpty() ? LIKE_NEW : GOOD;
      case "VERY_GOOD", "GOOD" -> GOOD;
      case "FAIR", "POOR" -> FAIR;
      default -> null;
    };
  }
}
