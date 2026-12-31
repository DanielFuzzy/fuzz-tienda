package com.cymbalvault.marketwatch.infrastructure.ebay;

import com.cymbalvault.marketwatch.domain.ItemCondition;
import java.util.List;

/**
 * eBay's numeric conditions, as its developer pages list them, and how they map to ours. Most used
 * instruments are just "Used" (3000), which says nothing about the grade.
 */
final class EbayConditions {

  private EbayConditions() {}

  /** What a listing's condition means here, or null when eBay didn't say. */
  static ItemCondition of(String id) {
    if (id == null) {
      return null;
    }
    return switch (id) {
      case "1000" -> ItemCondition.NEW;
      case "1500", "1750" -> ItemCondition.OPEN_BOX;
      case "2000", "2010", "2750" -> ItemCondition.EXCELLENT;
      case "2020", "4000" -> ItemCondition.VERY_GOOD;
      case "2030", "5000" -> ItemCondition.GOOD;
      case "6000" -> ItemCondition.FAIR;
      case "7000" -> ItemCondition.FOR_PARTS;
      case "2500", "3000" -> ItemCondition.USED;
      default -> null;
    };
  }

  /**
   * The ids to ask for so that nothing clearly worse comes back. "Used" stays in for every used
   * grade, because eBay can't tell the grade; those listings are then judged by the owner.
   *
   * @return empty when no filter is needed
   */
  static List<String> atLeast(ItemCondition least) {
    if (least == null || least == ItemCondition.FOR_PARTS) {
      return List.of();
    }
    return switch (least) {
      case NEW -> List.of("1000");
      case OPEN_BOX -> List.of("1000", "1500", "1750");
      case EXCELLENT -> List.of("1000", "1500", "1750", "2000", "2010", "2500", "2750", "3000");
      case VERY_GOOD ->
          List.of("1000", "1500", "1750", "2000", "2010", "2020", "2500", "2750", "3000", "4000");
      case GOOD ->
          List.of(
              "1000", "1500", "1750", "2000", "2010", "2020", "2030", "2500", "2750", "3000",
              "4000", "5000");
      case FAIR, USED ->
          List.of(
              "1000", "1500", "1750", "2000", "2010", "2020", "2030", "2500", "2750", "3000",
              "4000", "5000", "6000");
      case FOR_PARTS -> List.of();
    };
  }

  /** Whether eBay's ids express the minimum exactly. */
  static boolean exact(ItemCondition least) {
    return least == null
        || least == ItemCondition.NEW
        || least == ItemCondition.OPEN_BOX
        || least == ItemCondition.FOR_PARTS;
  }
}
