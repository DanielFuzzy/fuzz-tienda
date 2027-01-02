package com.cymbalvault.marketwatch.domain;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Offers, which searches found them, their history and the owner's reviews. */
public interface OfferRepository {

  Optional<DiscoveredOffer> find(UUID id);

  /** Locked until the end of the transaction. */
  Optional<DiscoveredOffer> lock(String provider, String marketplace, String externalId);

  /** Returns false when another run stored the same offer first. */
  boolean add(DiscoveredOffer offer);

  void update(DiscoveredOffer offer);

  /** Records that a subscription saw the offer in a run. */
  void sighted(UUID offerId, UUID subscriptionId, UUID executionId, Instant now);

  void addSnapshot(UUID offerId, Listing listing, Instant now);

  /** How many offers a run saw first. */
  int firstSeenBy(UUID executionId);

  Optional<Review> review(UUID offerId);

  void add(Review review);

  void update(Review review);

  void add(Decision decision);

  /** Keeps what the owner says about the quote of an offer, or forgets it when it is empty. */
  void correct(QuoteCorrection correction);

  Optional<Proposal> proposal(UUID offerId);

  /** Keeps the latest offer that the owner sent, in place of an earlier one. */
  void keep(Proposal proposal);

  void removeProposal(UUID offerId);

  /**
   * Saved or contacted offers of a provider that are still available and were last checked before
   * the given moment, the oldest first.
   */
  List<UUID> watched(String provider, Instant checkedBefore, int limit);

  /**
   * Removes what the provider said about offers it hasn't shown since the given moment, together
   * with their history. Their identity and the owner's decisions stay.
   *
   * @return how many offers were emptied
   */
  int forget(String provider, Instant unseenSince, Instant now);
}
