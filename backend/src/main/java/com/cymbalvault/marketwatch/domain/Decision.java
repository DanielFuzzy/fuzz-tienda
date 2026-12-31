package com.cymbalvault.marketwatch.domain;

import com.cymbalvault.shared.domain.Text;
import java.time.Instant;
import java.util.UUID;

/** One decision of the owner, kept as it was. */
public record Decision(
    UUID id, UUID offerId, DecisionAction action, String reason, Instant decidedAt) {

  public Decision {
    reason = Text.optional(reason, "Reason", 500);
  }

  public static Decision of(UUID offerId, DecisionAction action, String reason, Instant now) {
    return new Decision(UUID.randomUUID(), offerId, action, reason, now);
  }
}
