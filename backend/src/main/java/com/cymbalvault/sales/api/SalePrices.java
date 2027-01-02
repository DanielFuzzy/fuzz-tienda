package com.cymbalvault.sales.api;

import com.cymbalvault.shared.domain.Money;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** What is asked for a cymbal and what it was sold for. Only for the owner. */
public interface SalePrices {

  /** What a buyer paid. The costs are in the same currency, and null when they are unknown. */
  record Sold(
      LocalDate soldOn, Money price, BigDecimal fees, BigDecimal shipping, BigDecimal otherCosts) {}

  /** The price in the open listing, which may still be a draft. */
  Optional<Money> asking(UUID cymbalId);

  /**
   * @param since the day from which it has had this price on the marketplace
   */
  record Offer(Money price, LocalDate since) {}

  /** The price of a cymbal that is on the marketplace now, as far as the owner reported it. */
  Optional<Offer> offer(UUID cymbalId);

  /** The latest first. */
  List<Sold> sold(UUID cymbalId);

  record SoldCymbal(UUID cymbalId, Sold sold) {}

  /** Every recorded sale, the latest first. */
  List<SoldCymbal> allSold();
}
