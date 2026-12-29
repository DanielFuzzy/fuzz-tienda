package com.cymbalvault.sales.domain;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ListingRepository {

  void add(MarketplaceListing listing);

  /** Fails when the listing has changed since it was loaded. */
  void save(MarketplaceListing listing);

  Optional<MarketplaceListing> findById(UUID id);

  /** The latest change first. */
  List<MarketplaceListing> findAll();

  /** Oldest first. */
  List<MarketplaceListing.Change> history(UUID listingId);

  /** Oldest first. */
  List<MarketplaceListing.AskedPrice> prices(UUID listingId);
}
