package com.cymbalvault.pricing.domain;

import com.cymbalvault.shared.domain.Money;
import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * What a price leaves, all in its currency. Margin is a part of the price, markup a part of the
 * cost. The net figures also take off the costs of selling, and are null when none is known.
 *
 * @param markupPercent null for something that cost nothing
 * @param sellingCostsComplete false when one is unknown, so that less may be left
 */
public record Profit(
    Money price,
    BigDecimal cost,
    BigDecimal gross,
    BigDecimal marginPercent,
    BigDecimal markupPercent,
    BigDecimal sellingCosts,
    BigDecimal net,
    BigDecimal netMarginPercent,
    boolean sellingCostsComplete) {

  /**
   * @param price more than zero
   */
  public static Profit of(Money price, BigDecimal cost, SellingCosts costs) {
    BigDecimal gross = price.amount().subtract(cost);
    BigDecimal selling = costs.known();
    BigDecimal net = selling == null ? null : gross.subtract(selling);
    return new Profit(
        price,
        cost,
        gross,
        percent(gross, price.amount()),
        cost.signum() == 0 ? null : percent(gross, cost),
        selling,
        net,
        net == null ? null : percent(net, price.amount()),
        costs.complete());
  }

  private static BigDecimal percent(BigDecimal part, BigDecimal whole) {
    return part.multiply(BigDecimal.valueOf(100)).divide(whole, 1, RoundingMode.HALF_UP);
  }
}
