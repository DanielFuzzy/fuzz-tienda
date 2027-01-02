package com.cymbalvault.marketwatch.application;

import com.cymbalvault.marketwatch.domain.CriteriaCheck;
import com.cymbalvault.marketwatch.domain.DiscoveredOffer;
import com.cymbalvault.marketwatch.domain.Listing;
import com.cymbalvault.marketwatch.domain.OfferRepository;
import com.cymbalvault.marketwatch.domain.Review;
import com.cymbalvault.marketwatch.domain.SearchCriteria;
import com.cymbalvault.marketwatch.domain.SearchExecution.Counts;
import com.cymbalvault.marketwatch.domain.SearchSubscription;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Stores one page of results. Storing the same page again does no harm: an offer is found by its
 * provider, marketplace and id, and an old one is never new again.
 */
@Component
class OfferStore {

  private final OfferRepository offers;
  private final Screenings screenings;

  OfferStore(OfferRepository offers, Screenings screenings) {
    this.offers = offers;
    this.screenings = screenings;
  }

  /**
   * Must run in a transaction.
   *
   * @param seen ids already met in this run, filled here
   */
  Counts store(
      SearchSubscription subscription,
      SearchCriteria criteria,
      List<Listing> items,
      Set<String> seen,
      UUID executionId,
      boolean keepHistory,
      Instant now) {
    List<UUID> stored = new ArrayList<>();
    int created = 0;
    int updated = 0;
    int duplicates = 0;
    int rejected = 0;
    for (Listing listing : items) {
      if (!seen.add(listing.externalId())) {
        duplicates++;
        continue;
      }
      if (CriteriaCheck.misfit(criteria, listing).isPresent()) {
        rejected++;
        continue;
      }
      Optional<DiscoveredOffer> known =
          offers.lock(subscription.provider(), subscription.marketplace(), listing.externalId());
      if (known.isEmpty()) {
        DiscoveredOffer offer =
            DiscoveredOffer.found(
                subscription.provider(),
                subscription.marketplace(),
                criteria.category(),
                listing,
                executionId,
                now);
        if (offers.add(offer)) {
          offers.add(Review.fresh(offer.id(), now));
          offers.sighted(offer.id(), subscription.id(), executionId, now);
          stored.add(offer.id());
          if (keepHistory) {
            offers.addSnapshot(offer.id(), listing, now);
          }
          created++;
          continue;
        }
        // Another run stored it a moment ago.
        known =
            offers.lock(subscription.provider(), subscription.marketplace(), listing.externalId());
      }
      DiscoveredOffer offer = known.orElseThrow();
      boolean changed = offer.differsFrom(listing);
      offers.update(offer.seenAgain(listing, now));
      offers.sighted(offer.id(), subscription.id(), executionId, now);
      stored.add(offer.id());
      if (changed) {
        updated++;
        if (keepHistory) {
          offers.addSnapshot(offer.id(), listing, now);
        }
      }
    }
    screenings.screen(stored);
    return new Counts(1, items.size(), created, updated, duplicates, rejected, 0);
  }
}
