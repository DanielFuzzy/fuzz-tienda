package com.cymbalvault.pricing.application;

import com.cymbalvault.pricing.domain.Expense;
import com.cymbalvault.pricing.domain.Market;
import com.cymbalvault.pricing.domain.MarketRules;
import com.cymbalvault.pricing.domain.Profit;
import com.cymbalvault.shared.domain.Money;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** What the owner sees about costs and profit. None of it is for visitors. */
public final class PricingViews {

  private PricingViews() {}

  /**
   * One amount that was paid.
   *
   * @param purpose what an expense was for, or null for a purchase
   * @param original null when the price of a purchase is unknown
   * @param converted null when there is no rate
   * @param rate null when nothing had to be converted, like the two after it
   */
  public record CostLine(
      String purpose,
      Money original,
      Money converted,
      BigDecimal rate,
      LocalDate rateDate,
      String rateSource) {}

  /**
   * @param total null while a part of it can't be told, so that no profit is made up
   * @param complete false when shipping or taxes of a purchase are unknown
   */
  public record TotalCost(Money total, boolean complete, List<CostLine> lines) {}

  /**
   * @param asking the price it is offered for, only when that is in the currency of this market
   * @param profit at the asking price, or null
   * @param lowestPrice what reaches the owner's target, or null
   */
  public record MarketView(
      Market market,
      String currency,
      TotalCost cost,
      MarketRules rules,
      Money asking,
      Profit profit,
      Money lowestPrice) {}

  /**
   * @param cost in the currency of the sale
   * @param profit null while the cost can't be told
   */
  public record SoldView(LocalDate soldOn, Money price, TotalCost cost, Profit profit) {}

  public record PricingView(
      List<Expense> expenses, List<MarketView> markets, List<SoldView> sales) {}
}
