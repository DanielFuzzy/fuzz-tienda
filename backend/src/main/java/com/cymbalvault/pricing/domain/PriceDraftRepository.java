package com.cymbalvault.pricing.domain;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PriceDraftRepository {

  /** In place of what was known before. */
  void save(PriceDraft draft, Instant now);

  /** Keeps others from changing its price until the end of the transaction. */
  Optional<PriceDraft> lock(UUID id);

  Optional<PriceDraft> find(UUID id);

  List<UUID> ofModel(String modelKey);

  /** The draft is registered: its suggestions, decisions and searches are those of the cymbal. */
  void hand(UUID draftId, UUID cymbalId);
}
