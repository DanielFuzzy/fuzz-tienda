package com.cymbalvault.marketwatch.domain;

import com.cymbalvault.shared.domain.ConflictException;
import com.cymbalvault.shared.domain.Text;
import java.time.Instant;
import java.util.UUID;

/**
 * The owner's view of one offer, apart from what the provider says. Seeing the offer again never
 * changes it, so a dismissed offer stays dismissed until the owner restores it.
 */
public record Review(
    UUID offerId, ReviewState state, String note, Instant changedAt, long version) {

  public Review {
    note = Text.optional(note, "Note", 2000);
  }

  public static Review fresh(UUID offerId, Instant now) {
    return new Review(offerId, ReviewState.NEW, null, now, 0);
  }

  public Review decide(DecisionAction action, Instant now) {
    if (action.leadsTo() == state) {
      throw new ConflictException("scout_decision_same", "The offer is in that state already");
    }
    return new Review(offerId, action.leadsTo(), note, now, version);
  }

  public Review write(String text, Instant now) {
    return new Review(offerId, state, text, now, version);
  }
}
