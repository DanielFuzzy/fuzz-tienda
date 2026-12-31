package com.cymbalvault.marketwatch.domain;

import java.util.Optional;

/**
 * Checks what a provider returned against the criteria, as far as the listing tells. A provider
 * that can only approximate a criterion still never brings in what clearly breaks it.
 */
public final class CriteriaCheck {

  private CriteriaCheck() {}

  /** Why the listing doesn't fit, or empty when it fits or nobody can tell. */
  public static Optional<String> misfit(SearchCriteria criteria, Listing listing) {
    if (criteria.hasPrice()
        && listing.price() != null
        && criteria.currency().equals(listing.currency())) {
      if (criteria.minPrice() != null && listing.price().compareTo(criteria.minPrice()) < 0) {
        return Optional.of("price below the range");
      }
      if (criteria.maxPrice() != null && listing.price().compareTo(criteria.maxPrice()) > 0) {
        return Optional.of("price above the range");
      }
    }
    if (criteria.minCondition() != null && listing.condition() != null) {
      Optional<Boolean> good = listing.condition().atLeast(criteria.minCondition());
      if (good.isPresent() && !good.get()) {
        return Optional.of("condition below the minimum");
      }
    }
    if (!criteria.buyingFormats().isEmpty()
        && !listing.buyingFormats().isEmpty()
        && criteria.buyingFormats().stream().noneMatch(listing.buyingFormats()::contains)) {
      return Optional.of("buying format not wanted");
    }
    if (criteria.itemCountry() != null
        && listing.itemCountry() != null
        && !criteria.itemCountry().equals(listing.itemCountry())) {
      return Optional.of("item in another country");
    }
    return Optional.empty();
  }
}
