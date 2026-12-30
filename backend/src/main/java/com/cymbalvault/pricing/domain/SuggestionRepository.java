package com.cymbalvault.pricing.domain;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

public interface SuggestionRepository {

  void add(MarketPrice price);

  /**
   * Puts what a search found in place of what earlier ones found for these cymbals. What the owner
   * removed stays removed.
   *
   * @return how many are there now
   */
  int replaceFound(Collection<UUID> cymbalIds, List<MarketPrice> found);

  /** Returns false when there is no such price. */
  boolean removePrice(UUID id, Instant now);

  /** The latest first. */
  List<MarketPrice> pricesFor(Collection<UUID> cymbalIds);

  void add(PriceSuggestion suggestion);

  Optional<PriceSuggestion> find(UUID id);

  /** The latest first. */
  List<PriceSuggestion> suggestionsFor(UUID cymbalId);

  /** The latest of each cymbal and market, unless the owner has decided on it. Newest first. */
  List<PriceSuggestion> undecided();

  /** Returns false when it was decided before. */
  boolean add(PriceDecision decision);

  /** By suggestion. */
  Map<UUID, PriceDecision> decisionsFor(UUID cymbalId);
}
