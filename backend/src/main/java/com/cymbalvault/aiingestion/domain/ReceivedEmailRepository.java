package com.cymbalvault.aiingestion.domain;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ReceivedEmailRepository {

  /**
   * Adds it unless the same email was announced before.
   *
   * @return whether it is new
   */
  boolean add(ReceivedEmail email);

  void save(ReceivedEmail email);

  Optional<ReceivedEmail> findById(UUID id);

  /** Emails that became drafts for the same order, oldest first. */
  List<ReceivedEmail> findByOrder(String orderNumber);

  /** Emails since then that did not become drafts, newest first. */
  List<ReceivedEmail> findIgnored(Instant since, int limit);
}
