package com.cymbalvault.shopping.domain;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Port to where the lists are kept. */
public interface ShopLists {

  /** Newest first. */
  List<ShopEntry> of(UUID accountId, ShopList list);

  /**
   * Adds the cymbal unless it is there already or the list is full.
   *
   * @return false only when the list is full
   */
  boolean add(UUID accountId, ShopList list, UUID cymbalId, Instant at);

  void remove(UUID accountId, ShopList list, UUID cymbalId);

  /** Both lists of an account that is gone. */
  void forget(UUID accountId);
}
