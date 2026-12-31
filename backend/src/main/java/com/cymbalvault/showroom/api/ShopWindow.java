package com.cymbalvault.showroom.api;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

/**
 * What another module may ask about a cymbal that visitors see, such as whether it can be bought
 * and for how much. It tells nothing that the shop doesn't show anyway.
 */
public interface ShopWindow {

  /**
   * @param name such as {@code Zildjian K Custom Dark Ride 20"}
   * @param price what the shop asks: that of the listing, or else the one the owner approved
   */
  record ForSale(UUID cymbalId, String name, BigDecimal price, String currency) {}

  /** Empty for a cymbal that is not on show, can't be bought right now or has no price. */
  Optional<ForSale> forSale(UUID cymbalId);
}
