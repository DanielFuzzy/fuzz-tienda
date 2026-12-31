package com.cymbalvault.sales.application;

import com.cymbalvault.sales.api.SaleOffers;
import com.cymbalvault.sales.domain.Holds;
import com.cymbalvault.sales.domain.ListingRepository;
import com.cymbalvault.sales.domain.ListingStatus;
import com.cymbalvault.sales.domain.MarketplaceListing;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;

@Service
class OfferService implements SaleOffers {

  private final ListingRepository listings;
  private final Holds holds;

  OfferService(ListingRepository listings, Holds holds) {
    this.listings = listings;
    this.holds = holds;
  }

  /**
   * The latest listing of a cymbal counts, so one sold and offered again is available. Whatever
   * somebody is paying for is reserved.
   */
  @Override
  public Map<UUID, Offer> current() {
    List<MarketplaceListing> oldestFirst =
        listings.findAll().stream()
            .sorted(Comparator.comparing(MarketplaceListing::createdAt))
            .toList();
    Map<UUID, Offer> offers = new HashMap<>();
    for (MarketplaceListing listing : oldestFirst) {
      Offer offer = offer(listing);
      if (offer != null) {
        offers.put(listing.cymbalId(), offer);
      } else if (listing.progress().status() != ListingStatus.REMOVED) {
        offers.remove(listing.cymbalId());
      }
    }
    holds.all().keySet().stream()
        .filter(each -> offers.containsKey(each) && offers.get(each).state() == State.AVAILABLE)
        .forEach(each -> offers.put(each, new Offer(State.RESERVED, null, null, null)));
    return offers;
  }

  private static Offer offer(MarketplaceListing listing) {
    return switch (listing.progress().status()) {
      case READY, EXPORTED, PUBLISHED ->
          new Offer(
              State.AVAILABLE,
              listing.content().price(),
              listing.content().description(),
              listing.progress().status() == ListingStatus.PUBLISHED
                  ? listing.progress().url()
                  : null);
      case RESERVED -> new Offer(State.RESERVED, null, null, null);
      case SOLD -> new Offer(State.SOLD, null, null, null);
      case DRAFT, FAILED, PAUSED, REMOVED -> null;
    };
  }
}
