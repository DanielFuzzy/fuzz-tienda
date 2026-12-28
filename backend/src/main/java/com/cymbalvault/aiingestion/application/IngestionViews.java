package com.cymbalvault.aiingestion.application;

import com.cymbalvault.aiingestion.domain.Confidence;
import com.cymbalvault.aiingestion.domain.ProposedField;
import com.cymbalvault.aiingestion.domain.ReceivedEmail.Outcome;
import com.cymbalvault.aiingestion.domain.Review;
import com.cymbalvault.aiingestion.domain.SessionStatus;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface IngestionViews {

  /** Whether suggestions can be asked for, and who would receive the files. */
  /**
   * @param listens whether it can write down what the owner says
   */
  record Analyst(boolean available, String name, boolean listens) {}

  /** The subject is null unless an email started the draft. */
  record DraftView(UUID id, Instant createdAt, SessionStatus status, int files, String subject) {}

  /** An email that did not become a draft. The sender is null when it is not known. */
  record IgnoredEmail(String sender, Instant receivedAt, Outcome reason) {}

  /** Where purchases can be forwarded to. Without a setup only the first value means anything. */
  record Mailbox(
      boolean available,
      String address,
      List<String> approvedSenders,
      List<IgnoredEmail> ignored) {}

  /** The listing is null unless one was asked for. */
  record Confirmed(UUID cymbalId, UUID listingId) {}

  record Overview(Analyst analyst, List<DraftView> drafts, Mailbox mailbox) {}

  /** Another email about the same order. The cymbal is null while its draft is unfinished. */
  record SameOrder(UUID draftId, String subject, Instant receivedAt, UUID cymbalId) {}

  /** The email that started a draft. */
  record EmailView(
      String sender,
      String subject,
      Instant receivedAt,
      String orderNumber,
      int leftOut,
      List<SameOrder> sameOrder) {}

  record ProposalView(
      UUID id,
      ProposedField field,
      String value,
      Confidence confidence,
      UUID mediaId,
      String evidence,
      Review review,
      String confirmedValue) {}

  record SessionView(
      UUID id,
      SessionStatus status,
      String text,
      String note,
      String failure,
      String analyzedBy,
      UUID cymbalId,
      Analyst analyst,
      String form,
      EmailView email,
      List<ProposalView> proposals) {}
}
