package com.cymbalvault.marketwatch.application;

import com.cymbalvault.marketwatch.application.DiscoveryProvider.Capability;
import com.cymbalvault.marketwatch.application.DiscoveryProvider.Lookup;
import com.cymbalvault.marketwatch.domain.Destination;
import com.cymbalvault.marketwatch.domain.DiscoveredOffer;
import com.cymbalvault.marketwatch.domain.EquipmentCategory;
import com.cymbalvault.marketwatch.domain.EstafetaRates;
import com.cymbalvault.marketwatch.domain.ItemDetails;
import com.cymbalvault.marketwatch.domain.OfferRepository;
import com.cymbalvault.shared.domain.NotFoundException;
import com.cymbalvault.shared.domain.RuleViolationException;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Asks a provider again about one offer. The call happens outside any transaction. */
@Component
class OfferChecks {

  private final OfferRepository offers;
  private final ProviderRegistry providers;
  private final Usage usage;
  private final Screenings screenings;
  private final TransactionTemplate transaction;
  private final Clock clock;

  OfferChecks(
      OfferRepository offers,
      ProviderRegistry providers,
      Usage usage,
      Screenings screenings,
      PlatformTransactionManager transactions,
      Clock clock) {
    this.offers = offers;
    this.providers = providers;
    this.usage = usage;
    this.screenings = screenings;
    this.transaction = new TransactionTemplate(transactions);
    this.clock = clock;
  }

  /**
   * @return what the seller says beyond the listing, which is not stored
   * @throws ProviderException when the provider refuses or can't be reached
   */
  ItemDetails check(UUID offerId) {
    DiscoveredOffer offer = transaction.execute(_ -> offers.find(offerId).orElse(null));
    if (offer == null) {
      throw new NotFoundException("scout_offer_unknown", "Unknown offer " + offerId);
    }
    DiscoveryProvider provider = providers.ready(offer.provider());
    if (!provider.describe().capabilities().contains(Capability.ITEM_DETAILS)) {
      throw new RuleViolationException(
          "scout_refresh_unsupported",
          provider.describe().name() + " can't be asked about one item");
    }
    if (!usage.allows(offer.provider(), provider.describe().limits(), 1)) {
      throw new RuleViolationException(
          "scout_quota_reached", "The calls for today are used up. Try again tomorrow");
    }
    Lookup lookup;
    try {
      lookup = provider.lookup(offer.marketplace(), offer.externalId(), deliverTo(offer));
    } catch (ProviderException e) {
      usage.count(offer.provider(), e.calls());
      throw e;
    }
    boolean history = provider.describe().policy().keepsHistory();
    transaction.executeWithoutResult(_ -> {
      Instant now = clock.instant();
      usage.count(offer.provider(), lookup.calls());
      DiscoveredOffer current =
          offers.lock(offer.provider(), offer.marketplace(), offer.externalId()).orElseThrow();
      if (lookup.listing() == null) {
        offers.update(current.gone(now));
        return;
      }
      boolean changed = current.differsFrom(lookup.listing());
      offers.update(current.checked(lookup.listing(), now));
      screenings.screen(List.of(current.id()));
      if (changed && history) {
        offers.addSnapshot(current.id(), lookup.listing(), now);
      }
    });
    return lookup.details();
  }

  /**
   * A cymbal is quoted delivered in Mexico through Estafeta's address in Laredo, so eBay is asked
   * for shipping there. Anything else keeps the place its search asked for.
   */
  static Destination deliverTo(DiscoveredOffer offer) {
    if (offer.category() == EquipmentCategory.CYMBALS) {
      return EstafetaRates.WAREHOUSE;
    }
    return offer.listing() == null ? null : offer.listing().shippingTo();
  }
}
