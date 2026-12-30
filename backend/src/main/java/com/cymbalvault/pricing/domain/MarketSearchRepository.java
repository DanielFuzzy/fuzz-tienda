package com.cymbalvault.pricing.domain;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface MarketSearchRepository {

  /** Returns false when one for the model is going on. */
  boolean start(MarketSearchRun search);

  Optional<MarketSearchRun> find(UUID id);

  Optional<MarketSearchRun> latest(String modelKey, Market market);

  void finish(UUID id, Instant now, boolean failed, int found);
}
