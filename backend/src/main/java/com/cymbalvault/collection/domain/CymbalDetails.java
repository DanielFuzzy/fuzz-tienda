package com.cymbalvault.collection.domain;

import com.cymbalvault.shared.domain.RuleViolationException;
import com.cymbalvault.shared.domain.Text;
import java.util.UUID;

/** The editable description of a cymbal, replaced as a whole on every update. */
public record CymbalDetails(
    UUID modelId,
    String nickname,
    String serialNumber,
    CymbalSpecification specification,
    String notes) {

  public CymbalDetails {
    if (modelId == null) {
      throw new RuleViolationException("model_required", "Cymbal model is required");
    }
    nickname = Text.optional(nickname, "Nickname", 120);
    serialNumber = Text.optional(serialNumber, "Serial number", 120);
    specification = specification == null ? CymbalSpecification.unknown() : specification;
    notes = Text.optional(notes, "Notes", 4000);
  }
}
