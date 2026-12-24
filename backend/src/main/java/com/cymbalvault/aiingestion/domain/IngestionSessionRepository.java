package com.cymbalvault.aiingestion.domain;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface IngestionSessionRepository {

  void add(IngestionSession session);

  /** Fails when the session has changed since it was loaded. */
  void save(IngestionSession session);

  Optional<IngestionSession> findById(UUID id);

  /** Neither confirmed nor discarded, newest first. */
  List<IngestionSession> findUnfinished();
}
