package com.cymbalvault.aiingestion.domain;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface IngestionSessionRepository {

  void add(IngestionSession session);

  /** Fails when the session has changed since it was loaded. */
  void save(IngestionSession session);

  Optional<IngestionSession> findById(UUID id);

  /** What the owner typed so far, or null. It is not part of the session's rules or its version. */
  String findForm(UUID id);

  /** Does nothing for a finished session. */
  void saveForm(UUID id, String form);

  /** The language of the newest draft that has been analyzed. */
  Optional<OwnerLanguage> findLastLanguage();

  /** Neither confirmed nor discarded, newest first. Drafts of a batch are left to the batch. */
  List<IngestionSession> findUnfinished();
}
