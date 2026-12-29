package com.cymbalvault.collection.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * What can be told about a cymbal to somebody else. The serial number and the owner's private notes
 * are left out on purpose.
 */
public interface CymbalDescriptions {

  /** Null values are unknown. A weight that nobody measured is not told as a fact. */
  record Description(
      String manufacturer,
      String productLine,
      String model,
      String type,
      BigDecimal diameterInches,
      String alloy,
      Integer weightGrams,
      Integer productionYear,
      String finish,
      String markings) {}

  record Damage(String type, String description) {}

  record Condition(String grade, LocalDate assessedOn, List<Damage> damage) {}

  /** Empty for unknown cymbals. */
  Optional<Description> describe(UUID cymbalId);

  /** The latest assessment. Empty when the cymbal was never assessed. */
  Optional<Condition> condition(UUID cymbalId);

  /** The grades that {@link Condition} can contain, from best to worst. */
  List<String> grades();
}
