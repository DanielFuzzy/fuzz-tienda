package com.cymbalvault.sales.api;

import com.cymbalvault.shared.domain.Money;
import java.time.Instant;
import java.util.Collection;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Keeps cymbals for somebody who is paying for them. A cymbal is one of a kind, so only one order
 * can hold it, and it shows as reserved meanwhile. Call all of them in the transaction of the
 * order.
 */
public interface CheckoutHolds {

  /**
   * All or none.
   *
   * @param until when the payment should be decided. The hold itself only ends when the order says
   *     so, because a payment can arrive later
   * @return those that can't be had. Unless it is empty, nothing is held
   */
  Set<UUID> hold(UUID orderId, Collection<UUID> cymbalIds, Instant until);

  /** For a payment that won't come. Does nothing for an order that holds nothing. */
  void release(UUID orderId);

  /**
   * Records the sales and ends the holds and listings.
   *
   * @param prices what was paid for each cymbal
   * @param note for the owner, such as the number of the order
   * @return those that could not be sold, because the hold was gone and somebody else has them
   */
  Set<UUID> sell(UUID orderId, Map<UUID, Money> prices, String note);
}
