package com.cymbalvault.aiingestion.domain;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PhotoBatchRepository {

  void add(PhotoBatch batch);

  /** Fails when the batch has changed since it was loaded. */
  void save(PhotoBatch batch);

  Optional<PhotoBatch> findById(UUID id);

  /** Newest first. */
  List<PhotoBatch> findUnfinished();
}
