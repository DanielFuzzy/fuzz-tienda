package com.cymbalvault.pricing.domain;

import com.cymbalvault.shared.domain.Money;
import com.cymbalvault.shared.domain.RuleViolationException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * What selling usually costs in a market, and what a sale should leave. Null means that the owner
 * has not said it. Nothing is assumed instead.
 *
 * @param minimumProfit after the costs of selling
 * @param minimumMarginPercent after the costs of selling, as a part of the price
 * @param usedPercent what a used cymbal is worth as a part of a new one. The owner's usual value if
 *     it is null
 */
public record MarketRules(
    Market market,
    BigDecimal feePercent,
    BigDecimal shipping,
    BigDecimal otherCosts,
    BigDecimal minimumProfit,
    BigDecimal minimumMarginPercent,
    BigDecimal usedPercent) {

  private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
  private static final BigDecimal HIGHEST_PERCENT = BigDecimal.valueOf(99);

  /** What the owner expects a cymbal to keep of its price once it is used. */
  private static final BigDecimal USUAL_USED_PERCENT = new BigDecimal("70.00");

  public MarketRules {
    usedPercent = usedPercent == null ? USUAL_USED_PERCENT : usedPercent;
    requirePercent(usedPercent);
    if (usedPercent.compareTo(BigDecimal.ONE) < 0) {
      throw new RuleViolationException(
          "used_percent_invalid", "A used cymbal must be worth at least 1% of a new one");
    }
    requirePercent(feePercent);
    requirePercent(minimumMarginPercent);
    Stream.of(
            Optional.ofNullable(shipping),
            Optional.ofNullable(otherCosts),
            Optional.ofNullable(minimumProfit))
        .flatMap(Optional::stream)
        .forEach(amount -> new Money(amount, market.currency()));
  }

  public static MarketRules unknown(Market market) {
    return new MarketRules(market, null, null, null, null, null, null);
  }

  public SellingCosts costsAt(BigDecimal price) {
    return new SellingCosts(
        feePercent == null
            ? null
            : price.multiply(feePercent).divide(HUNDRED, price.scale(), RoundingMode.HALF_UP),
        shipping,
        otherCosts);
  }

  public boolean hasTarget() {
    return minimumProfit != null || minimumMarginPercent != null;
  }

  /**
   * The lowest whole price that leaves what the owner wants. Costs of selling that are unknown are
   * not in it. Empty without a target, or when no price can reach it.
   */
  public Optional<Money> lowestPrice(BigDecimal cost) {
    if (!hasTarget()) {
      return Optional.empty();
    }
    BigDecimal fixed = cost.add(orZero(shipping)).add(orZero(otherCosts));
    BigDecimal kept = HUNDRED.subtract(orZero(feePercent));
    BigDecimal keptWithMargin = kept.subtract(orZero(minimumMarginPercent));
    if (keptWithMargin.signum() <= 0) {
      return Optional.empty();
    }
    BigDecimal forProfit = priceFor(fixed.add(orZero(minimumProfit)), kept);
    BigDecimal forMargin = priceFor(fixed, keptWithMargin);
    return Optional.of(new Money(forProfit.max(forMargin), market.currency()));
  }

  private static BigDecimal priceFor(BigDecimal needed, BigDecimal keptPercent) {
    return needed.multiply(HUNDRED).divide(keptPercent, 0, RoundingMode.CEILING);
  }

  private static void requirePercent(BigDecimal value) {
    if (value != null
        && (value.signum() < 0
            || value.compareTo(HIGHEST_PERCENT) > 0
            || value.stripTrailingZeros().scale() > 2)) {
      throw new RuleViolationException(
          "percent_invalid", "Enter a percentage from 0 to 99 with at most 2 decimals");
    }
  }

  private static BigDecimal orZero(BigDecimal value) {
    return value == null ? BigDecimal.ZERO : value;
  }
}
