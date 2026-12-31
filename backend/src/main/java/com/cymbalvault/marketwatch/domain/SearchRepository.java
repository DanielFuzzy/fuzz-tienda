package com.cymbalvault.marketwatch.domain;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Search definitions and their subscriptions. */
public interface SearchRepository {

  /** The latest first. */
  List<SearchDefinition> definitions(boolean withArchived);

  Optional<SearchDefinition> definition(UUID id);

  void add(SearchDefinition definition);

  /** Fails when somebody changed it in the meantime. */
  void update(SearchDefinition definition);

  List<SearchSubscription> subscriptionsOf(UUID definitionId);

  List<SearchSubscription> subscriptions();

  Optional<SearchSubscription> subscription(UUID id);

  /** Nobody else can change it until the end of the transaction. */
  Optional<SearchSubscription> lockSubscription(UUID id);

  void add(SearchSubscription subscription);

  void update(SearchSubscription subscription);

  /**
   * Active subscriptions that are due, the oldest first, locked until the end of the transaction.
   * Others running at the same time skip them, so two instances never take the same one.
   */
  List<SearchSubscription> lockDue(Instant now, int limit);
}
