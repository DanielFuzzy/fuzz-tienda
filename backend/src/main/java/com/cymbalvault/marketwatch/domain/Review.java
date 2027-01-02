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
    UUID offerId,
    ReviewState state,
    String note,
    Verdict verdict,
    Instant changedAt,
    long version) {

  public Review {
    note = Text.optional(note, "Note", 2000);
  }

  public static Review fresh(UUID offerId, Instant now) {
    return new Review(offerId, ReviewState.NEW, null, null, now, 0);
  }

  public Review decide(DecisionAction action, Instant now) {
    if (action.leadsTo() == state) {
      throw new ConflictException("scout_decision_same", "The offer is in that state already");
    }
    // Bringing an offer back starts over, so a slip can be undone.
    Verdict kept = action == DecisionAction.RESTORE ? null : verdict;
    return new Review(offerId, action.leadsTo(), note, kept, now, version);
  }

  /** What was bought stays bought, whatever is noted about an offer. */
  public Review propose(DecisionAction action, Instant now) {
    ReviewState next = state == ReviewState.PURCHASED ? state : action.leadsTo();
    return new Review(offerId, next, note, verdict, now, version);
  }

  public Review write(String text, Instant now) {
    return new Review(offerId, state, text, verdict, now, version);
  }

  /**
   * A good deal is saved and anything else dismissed, unless the owner is already past that and has
   * contacted the seller or bought it.
   */
  public Review judge(Verdict judged) {
    boolean further = state == ReviewState.CONTACTED || state == ReviewState.PURCHASED;
    ReviewState next =
        further ? state : (judged.good() ? ReviewState.SAVED : ReviewState.DISMISSED);
    return new Review(offerId, next, note, judged, judged.judgedAt(), version);
  }
}
