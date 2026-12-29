package com.cymbalvault.valuation.api;

import com.cymbalvault.shared.domain.Money;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

/** Listings of similar cymbals that the owner entered for a valuation. */
public interface ListingEvidence {

  /**
   * @param sold false for an asking price
   */
  record Listing(String title, String url, boolean sold, Money price, LocalDate seenOn) {}

  List<Listing> listingsFor(Collection<UUID> cymbalIds);
}
