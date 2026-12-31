package com.cymbalvault.marketwatch.domain;

import java.util.Optional;
import java.util.UUID;

public interface ExecutionRepository {

  Optional<SearchExecution> find(UUID id);

  /** Nobody else can change it until the end of the transaction. */
  Optional<SearchExecution> lock(UUID id);

  /** Returns false when another run of the same subscription is still open. */
  boolean add(SearchExecution execution);

  void update(SearchExecution execution);

  /** The open run of a subscription, if there is one. */
  Optional<SearchExecution> openOf(UUID subscriptionId);
}
