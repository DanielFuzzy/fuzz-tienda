package com.cymbalvault.collection.api;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * What anybody may know about the cymbals in the collection. Whatever is not listed here stays
 * private, above all serial numbers, nicknames, markings, notes and details of damage.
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

  /** Every cymbal that is not archived, by name. */
  List<Exhibit> inCollection();
}
