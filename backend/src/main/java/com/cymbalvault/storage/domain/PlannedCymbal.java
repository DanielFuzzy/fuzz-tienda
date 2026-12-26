package com.cymbalvault.storage.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * One cymbal of a plan. The key names it from the start, the cymbal id only exists once it is
 * registered.
 *
 * @param place where it should stand, or null while no column can take it
 * @param chosenByOwner whether the owner picked the column, so that no calculation changes it
 * @param placedAt when the owner confirmed that it stands in its storage, or null
 */
public record PlannedCymbal(
    UUID key,
    UUID cymbalId,
    String name,
    String type,
    BigDecimal diameterInches,
    Integer weightGrams,
    boolean measured,
    PlannedPlace place,
    boolean chosenByOwner,
    Instant placedAt) {

  /** The name under which it stands in a drawer, or would stand there. */
  public UUID standsAs() {
    return cymbalId == null ? key : cymbalId;
  }

  public boolean isRegistered() {
    return cymbalId != null;
  }

  public boolean isPlaced() {
    return placedAt != null;
  }

  CymbalFacts facts() {
    return new CymbalFacts(standsAs(), type, diameterInches, weightGrams, measured);
  }

  PlannedCymbal at(PlannedPlace newPlace, boolean byOwner) {
    return new PlannedCymbal(
        key,
        cymbalId,
        name,
        type,
        diameterInches,
        weightGrams,
        measured,
        newPlace,
        byOwner,
        placedAt);
  }

  PlannedCymbal placed(Instant now) {
    return new PlannedCymbal(
        key,
        cymbalId,
        name,
        type,
        diameterInches,
        weightGrams,
        measured,
        place,
        chosenByOwner,
        now);
  }
}
