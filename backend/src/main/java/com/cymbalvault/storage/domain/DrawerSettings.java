package com.cymbalvault.storage.domain;

import com.cymbalvault.shared.domain.RuleViolationException;
import com.cymbalvault.shared.domain.Text;

/** What a drawer may hold according to the owner. Unless verified, the limit is a rough value. */
public record DrawerSettings(int limitGrams, boolean limitVerified, String notes) {

  public DrawerSettings {
    if (limitGrams < 1 || limitGrams > 1_000_000) {
      throw new RuleViolationException(
          "drawer_limit_out_of_range", "The limit must be between 1 g and 1000 kg");
    }
    notes = Text.optional(notes, "Notes", 2000);
  }
}
