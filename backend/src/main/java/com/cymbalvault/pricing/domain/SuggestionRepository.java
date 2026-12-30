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
   * Puts what a search found in place of what earlier ones found for the model. What the owner
   * removed stays removed.
   *
   * @return how many are there now
   */
  int replaceFound(String modelKey, List<MarketPrice> found);

  /** Returns false when there is no such price. */
  boolean removePrice(UUID id, Instant now);

  /** Entered for one of the cymbals, or found for the model. The latest first. */
  List<MarketPrice> pricesFor(Collection<UUID> cymbalIds, String modelKey);

  void add(PriceSuggestion suggestion);

  Optional<PriceSuggestion> find(UUID id);

  /** The latest first. */
  List<PriceSuggestion> suggestionsFor(UUID cymbalId);

  /** The latest of each cymbal and market, unless the owner has decided on it. Newest first. */
  List<PriceSuggestion> undecided();

  /** Returns false when it was decided before. */
  boolean add(PriceDecision decision);

  /** Also in place of an earlier one. Only for a draft, which nothing else depends on yet. */
  void replace(PriceDecision decision);

  /** By suggestion. */
  Map<UUID, PriceDecision> decisionsFor(UUID cymbalId);
}
