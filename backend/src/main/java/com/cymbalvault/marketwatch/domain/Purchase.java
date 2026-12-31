package com.cymbalvault.marketwatch.domain;

import com.cymbalvault.marketwatch.api.OpportunityPurchased;
import com.cymbalvault.shared.domain.AggregateRoot;
import java.time.Instant;
import java.util.UUID;

/** The owner bought a find. Carries the event for whoever offers a next step, nothing more. */
public final class Purchase extends AggregateRoot {

  public Purchase(DiscoveredOffer offer, Instant now) {
    Listing listing = offer.listing();
    raise(
        new OpportunityPurchased(
            UUID.randomUUID(),
            now,
            offer.id(),
            offer.provider(),
            offer.category() == null ? null : offer.category().name(),
            listing == null ? null : listing.title(),
            listing == null ? null : listing.url()));
  }
}
