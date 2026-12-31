package com.cymbalvault.bargaining.api;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * The prices that the shop and a client agreed on, for the checkout once there is one. The cart
 * then charges this instead of what is asked.
 */
public interface AgreedPrices {

  /**
   * @param offerId which offer led to it
   * @param until when it no longer holds
   */
  record Agreed(UUID offerId, BigDecimal price, String currency, Instant until) {}

  /** Only while it still holds, and only for the client who made the offer. */
  Optional<Agreed> agreedFor(UUID accountId, UUID cymbalId);
}
