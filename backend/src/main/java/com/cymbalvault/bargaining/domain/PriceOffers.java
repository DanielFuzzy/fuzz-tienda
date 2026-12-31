package com.cymbalvault.bargaining.domain;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** Port to where offers and the rules about them are kept. */
public interface PriceOffers {

  void add(PriceOffer offer);

  /**
   * Saves a change, unless somebody else changed the offer since it was read.
   *
   * @return false when the version no longer matches
   */
  boolean update(PriceOffer offer);

  Optional<PriceOffer> byId(UUID id);

  /** Newest first. */
  List<PriceOffer> ofAccount(UUID accountId);

  /**
   * Newest first.
   *
   * @param openOnly only those that wait for the shop or the client, or hold an agreed price
   */
  List<PriceOffer> all(boolean openOnly, int limit);

  /** Every offer that a client ever made on a cymbal. */
  int countOf(UUID accountId, UUID cymbalId);

  /** Those of a client that wait for somebody. */
  int openOf(UUID accountId);

  /** The agreed price of a cymbal that still holds, if there is one. */
  Optional<PriceOffer> agreedOn(UUID cymbalId);

  /** Those whose time ran out, for whatever they wait for. */
  List<PriceOffer> due(Instant now);

  /** Every offer of an account that is gone. */
  void forget(UUID accountId);

  OfferRules rules();

  void saveRules(OfferRules rules, String by, Instant at);

  boolean fixed(UUID cymbalId);

  /** Of these cymbals, those with a fixed price. */
  Set<UUID> fixedAmong(Collection<UUID> cymbalIds);

  void fix(UUID cymbalId, String by, Instant at);

  void unfix(UUID cymbalId);
}
