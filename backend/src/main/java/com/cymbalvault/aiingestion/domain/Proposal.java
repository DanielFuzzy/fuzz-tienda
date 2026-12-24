package com.cymbalvault.aiingestion.domain;

import com.cymbalvault.shared.domain.Text;
import java.util.Optional;
import java.util.UUID;

/**
 * One suggested value with the evidence for it. The suggestion itself never changes; the review
 * records next to it what the owner decided.
 *
 * @param mediaId the file it was read from, or null for the pasted text
 */
public record Proposal(
    UUID id,
    ProposedField field,
    String value,
    Confidence confidence,
    UUID mediaId,
    String evidence,
    Review review,
    String confirmedValue) {

  private static final int MAX_EVIDENCE = 500;

  /** Empty when the value makes no sense or nothing supports it. */
  public static Optional<Proposal> of(
      ProposedField field, String value, Confidence confidence, UUID mediaId, String evidence) {
    if (field == null || confidence == null || evidence == null || evidence.isBlank()) {
      return Optional.empty();
    }
    String reason = evidence.strip();
    String shortened =
        reason.length() > MAX_EVIDENCE ? reason.substring(0, MAX_EVIDENCE - 1) + "…" : reason;
    return field
        .normalize(value)
        .map(normal ->
            new Proposal(
                UUID.randomUUID(),
                field,
                normal,
                confidence,
                mediaId,
                shortened,
                Review.PROPOSED,
                null));
  }

  /** The final value is null when the owner did not use the suggestion. */
  Proposal reviewed(String finalValue) {
    String confirmed = Text.optional(finalValue, "Confirmed value", 4000);
    if (confirmed == null) {
      return with(Review.REJECTED, null);
    }
    String normal = field.normalize(confirmed).orElse(confirmed);
    return with(normal.equals(value) ? Review.ACCEPTED : Review.EDITED, normal);
  }

  private Proposal with(Review newReview, String newValue) {
    return new Proposal(id, field, value, confidence, mediaId, evidence, newReview, newValue);
  }
}
