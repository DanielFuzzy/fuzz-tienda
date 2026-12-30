package com.cymbalvault.collection.api;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Lets another module register a cymbal that the owner has confirmed, in its own transaction. */
public interface CymbalRegistration {

  record Damage(String type, String description) {}

  record FirstAssessment(LocalDate assessedOn, String grade, List<Damage> damage, String notes) {}

  /** The assessment is null when the owner made none, the weight source when it is not known. */
  record NewCymbal(
      UUID modelId,
      String nickname,
      String serialNumber,
      Integer weightGrams,
      String weightSource,
      Integer productionYear,
      String finish,
      String markings,
      String notes,
      FirstAssessment assessment) {}

  /** Refused unless the owner has approved a selling price for the draft. */
  UUID register(NewCymbal cymbal, UUID draftId);
}
