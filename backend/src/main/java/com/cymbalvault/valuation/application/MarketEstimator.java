package com.cymbalvault.valuation.application;

import com.cymbalvault.shared.domain.Money;
import com.cymbalvault.valuation.domain.MarketListing;
import java.util.List;
import java.util.Optional;

/**
 * Suggests an amount from comparable listings. It only suggests: the owner records the valuation.
 * An estimator backed by market data or AI can take the place of the current one.
 */
public interface MarketEstimator {

  /**
   * @param used how many listings the amount is based on
   * @param asked how many of those are asking prices and not sales
   * @param leftOut listings whose price could not be converted
   */
  record Estimate(Money amount, Money lowest, Money highest, int used, int asked, int leftOut) {}

  /** Empty when no listing could be used. */
  Optional<Estimate> estimate(String currency, List<MarketListing> listings);
}
