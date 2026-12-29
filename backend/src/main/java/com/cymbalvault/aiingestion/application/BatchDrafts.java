package com.cymbalvault.aiingestion.application;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** The drafts of a batch, in the order of their groups, with the sheets the owner has checked. */
public interface BatchDrafts {

  /**
   * @param sheet null until the owner has checked it
   * @param changedSince whether something was typed after that
   */
  record BatchDraft(UUID draftId, Sheet sheet, boolean changedSince) {}

  void add(UUID batchId, UUID draftId, int position);

  List<BatchDraft> of(UUID batchId);

  /** The batch this draft belongs to, if it belongs to one. */
  Optional<UUID> batchOf(UUID draftId);

  /** What the owner said about the whole batch this draft belongs to, if it belongs to one. */
  Optional<String> noteAbout(UUID draftId);

  /** The form is what the sheet was made from. It is kept with the draft at the same time. */
  void saveSheet(UUID draftId, Sheet sheet, String form);
}
