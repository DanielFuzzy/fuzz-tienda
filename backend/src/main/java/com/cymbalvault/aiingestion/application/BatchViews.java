package com.cymbalvault.aiingestion.application;

import com.cymbalvault.aiingestion.application.IngestionViews.Analyst;
import com.cymbalvault.aiingestion.domain.BatchStatus;
import com.cymbalvault.aiingestion.domain.Confidence;
import com.cymbalvault.aiingestion.domain.SessionStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface BatchViews {

  record GroupView(UUID id, List<UUID> photos, Confidence confidence, String evidence) {}

  /** What the owner has checked, as far as it matters for an overview. */
  record SheetView(
      String name,
      String type,
      BigDecimal diameterInches,
      Integer weightGrams,
      boolean weightMeasured,
      boolean onItsWay) {}

  /**
   * One cymbal of the batch.
   *
   * @param name what it seems to be, or null when nothing is known yet
   * @param sheet null until the owner has checked it
   * @param version changes whenever something new is known about it
   * @param changedSince whether something was typed after that, so that it has to be saved again
   */
  record BatchDraftView(
      UUID id,
      SessionStatus status,
      long version,
      String failure,
      String name,
      SheetView sheet,
      boolean changedSince,
      UUID cymbalId) {}

  /** The groups only matter until they are confirmed, the drafts from then on. */
  record BatchView(
      UUID id,
      BatchStatus status,
      Instant createdAt,
      String note,
      String failure,
      String groupedBy,
      Analyst analyst,
      List<GroupView> groups,
      List<BatchDraftView> drafts) {}

  record OpenBatchView(UUID id, Instant createdAt, BatchStatus status, int photos, int cymbals) {}

  /** The problem is null when the cymbal is registered. */
  record RegisteredView(UUID draftId, UUID cymbalId, String problem) {}
}
