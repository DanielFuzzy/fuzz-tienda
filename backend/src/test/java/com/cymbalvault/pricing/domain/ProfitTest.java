package com.cymbalvault.pricing.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cymbalvault.shared.domain.Money;
import com.cymbalvault.shared.domain.RuleViolationException;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class ProfitTest {

  private static BigDecimal n(String value) {
    return value == null ? null : new BigDecimal(value);
  }

  private static MarketRules rules(
      String fee, String shipping, String other, String profit, String margin) {
    return new MarketRules(
        Market.MEXICO, n(fee), n(shipping), n(other), n(profit), n(margin), null);
  }

  private static Profit at(String price, String cost, MarketRules rules) {
    return Profit.of(new Money(n(price), "MXN"), n(cost), rules.costsAt(n(price)));
  }

  @Test
  void marginIsAPartOfThePriceAndMarkupAPartOfTheCost() {
    Profit profit = at("1500", "1000", rules("10", "50", "0", null, null));
    assertThat(profit.gross()).isEqualByComparingTo("500");
    assertThat(profit.marginPercent()).isEqualByComparingTo("33.3");
    assertThat(profit.markupPercent()).isEqualByComparingTo("50");
    assertThat(profit.sellingCosts()).isEqualByComparingTo("200");
    assertThat(profit.net()).isEqualByComparingTo("300");
    assertThat(profit.netMarginPercent()).isEqualByComparingTo("20");
    assertThat(profit.sellingCostsComplete()).isTrue();
  }

  @Test
  void whatIsUnknownIsNeverTakenForZero() {
    Profit nothing = at("1500", "1000", MarketRules.unknown(Market.MEXICO));
    assertThat(nothing.net()).isNull();
    assertThat(nothing.sellingCosts()).isNull();
    Profit some = at("1500", "1000", rules("10", null, null, null, null));
    assertThat(some.net()).isEqualByComparingTo("350");
    assertThat(some.sellingCostsComplete()).isFalse();
  }

  @Test
  void aLossIsShownAndAGiftHasNoMarkup() {
    assertThat(at("800", "1000", rules("0", "0", "0", null, null)).net())
        .isEqualByComparingTo("-200");
    Profit gift = at("800", "0", rules("0", "0", "0", null, null));
    assertThat(gift.markupPercent()).isNull();
    assertThat(gift.marginPercent()).isEqualByComparingTo("100");
  }

  @Test
  void theLowestPriceReachesBothTargetsAndOneLessDoesNot() {
    MarketRules rules = rules("10", "50", "0", "200", "25");
    BigDecimal lowest = rules.lowestPrice(n("1000")).orElseThrow().amount();
    // Fees and margin leave 65 % of the price for 1050.
    assertThat(lowest).isEqualByComparingTo("1616");
    Profit reached = Profit.of(new Money(lowest, "MXN"), n("1000"), rules.costsAt(lowest));
    assertThat(reached.net()).isGreaterThanOrEqualTo(lowest.multiply(n("0.25")));
    BigDecimal less = lowest.subtract(BigDecimal.ONE);
    Profit missed = Profit.of(new Money(less, "MXN"), n("1000"), rules.costsAt(less));
    assertThat(missed.net()).isLessThan(less.multiply(n("0.25")));
    assertThat(rules("0", "0", "0", "500", null).lowestPrice(n("1000")).orElseThrow().amount())
        .isEqualByComparingTo("1500");
  }

  @Test
  void thereIsNoLowestPriceWithoutATargetOrWhenNoneReachesIt() {
    assertThat(rules("10", "50", "0", null, null).lowestPrice(n("1000"))).isEmpty();
    assertThat(rules("50", null, null, null, "60").lowestPrice(n("1000"))).isEmpty();
    assertThatThrownBy(() -> rules("100", null, null, null, null))
        .isInstanceOf(RuleViolationException.class);
    assertThatThrownBy(() -> rules(null, "-1", null, null, null))
        .isInstanceOf(RuleViolationException.class);
  }
}
