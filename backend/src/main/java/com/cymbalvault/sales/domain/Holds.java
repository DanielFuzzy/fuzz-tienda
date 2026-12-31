package com.cymbalvault.sales.domain;

import java.time.Instant;
import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Port to the cymbals that somebody is paying for. */
public interface Holds {

  /**
   * Until the end of the transaction, nobody else can hold or sell these. Always lock before
   * looking whether a cymbal is free.
   */
  void lock(Collection<UUID> cymbalIds);

  void add(UUID cymbalId, UUID orderId, Instant now, Instant until);

  void removeOf(UUID orderId);

  /** The order that holds a cymbal. */
  Optional<UUID> holderOf(UUID cymbalId);

  /** Orders by the cymbals they hold. */
  Map<UUID, UUID> all();
}
