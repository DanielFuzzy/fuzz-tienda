package com.cymbalvault.aiingestion.application;

import com.cymbalvault.aiingestion.domain.Confidence;
import com.cymbalvault.aiingestion.domain.ProposedField;
import com.cymbalvault.aiingestion.domain.Review;
import com.cymbalvault.aiingestion.domain.SessionStatus;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface IngestionViews {

  /** Whether suggestions can be asked for, and who would receive the files. */
  record Analyst(boolean available, String name) {}

  record DraftView(UUID id, Instant createdAt, SessionStatus status, int files) {}

  record Overview(Analyst analyst, List<DraftView> drafts) {}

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
      String failure,
      String analyzedBy,
      UUID cymbalId,
      Analyst analyst,
      String form,
      List<ProposalView> proposals) {}
}
