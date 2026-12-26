package com.cymbalvault.sales.api;

import com.cymbalvault.shared.domain.Money;
import java.util.Map;
import java.util.UUID;

/** What the owner has approved for buyers. Drafts and their prices are never part of it. */
public interface SaleOffers {

  enum State {
    AVAILABLE,
    RESERVED,
    /** Sold, though the cymbal may not be archived yet. */
    SOLD
  }

  /**
   * @param price null unless available
   * @param description the approved text for buyers, null unless available
   * @param url the published listing, or null
   */
  record Offer(State state, Money price, String description, String url) {}

  /** By cymbal. Whatever is absent is not for sale. */
  Map<UUID, Offer> current();
}
