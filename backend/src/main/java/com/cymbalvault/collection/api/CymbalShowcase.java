package com.cymbalvault.collection.api;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * What anybody may know about the cymbals in the collection. Whatever is not listed here stays
 * private, above all serial numbers, nicknames, markings and notes. Of the damage, only what the
 * owner approved in the latest assessment is public, so that buyers know what they get.
 */
public interface CymbalShowcase {

  /**
   * Null values are unknown.
   *
   * @param weightGrams only when the owner weighed it
   * @param grade of the latest assessment
   * @param recency smaller for those that were registered later
   */
  record Exhibit(
      UUID id,
      String manufacturer,
      String productLine,
      String model,
      String type,
      BigDecimal diameterInches,
      String alloy,
      Integer weightGrams,
      Integer productionYear,
      String finish,
      String grade,
      int recency) {}

  /**
   * @param type one of the kinds of damage
   * @param description where it is and how it looks, or null
   */
  record Defect(String type, String description) {}

  /** Every cymbal that is not archived, by name. */
  List<Exhibit> inCollection();

  /**
   * The damage of the latest assessment, in the order the owner recorded it. Empty when there is
   * none, or when it was never assessed. Earlier assessments and their notes stay private.
   */
  List<Defect> defectsOf(UUID cymbalId);
}
