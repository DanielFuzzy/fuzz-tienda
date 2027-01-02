package com.cymbalvault.pricing.application;

import com.cymbalvault.acquisition.api.AcquisitionCosts;
import com.cymbalvault.acquisition.api.AcquisitionCosts.Purchase;
import com.cymbalvault.collection.api.CymbalDirectory;
import com.cymbalvault.currency.api.ExchangeRates;
import com.cymbalvault.pricing.application.PricingViews.CostLine;
import com.cymbalvault.pricing.application.PricingViews.MarketView;
import com.cymbalvault.pricing.application.PricingViews.PricingView;
import com.cymbalvault.pricing.application.PricingViews.SoldView;
import com.cymbalvault.pricing.application.PricingViews.TotalCost;
import com.cymbalvault.pricing.domain.Expense;
import com.cymbalvault.pricing.domain.Market;
import com.cymbalvault.pricing.domain.MarketRules;
import com.cymbalvault.pricing.domain.PriceDraft.Paid;
import com.cymbalvault.pricing.domain.PricingRepository;
import com.cymbalvault.pricing.domain.Profit;
import com.cymbalvault.pricing.domain.SellingCosts;
import com.cymbalvault.sales.api.SalePrices;
import com.cymbalvault.sales.api.SalePrices.Sold;
import com.cymbalvault.shared.domain.Money;
import com.cymbalvault.shared.domain.NotFoundException;
import com.cymbalvault.shared.domain.RuleViolationException;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Compares what a cymbal cost with what it brings in, for each market by itself. Only costs are
 * converted, at the rate of the day they were paid. Has no transaction around it, because looking
 * up a rate can take a while.
 */
@Service
public class PricingService {

  private static final Logger LOG = LoggerFactory.getLogger(PricingService.class);

  /**
   * @param profits for each price, in the order asked
   * @param lowestPrice what reaches the owner's target, or null without one
   */
  public record Prospect(List<Profit> profits, Money lowestPrice) {}

  private final PricingRepository pricing;
  private final AcquisitionCosts purchases;
  private final SalePrices sales;
  private final CymbalDirectory cymbals;
  private final ExchangeRates rates;
  private final Clock clock;

  PricingService(
      PricingRepository pricing,
      AcquisitionCosts purchases,
      SalePrices sales,
      CymbalDirectory cymbals,
      ExchangeRates rates,
      Clock clock) {
    this.pricing = pricing;
    this.purchases = purchases;
    this.sales = sales;
    this.cymbals = cymbals;
    this.rates = rates;
    this.clock = clock;
  }

  public PricingView ofCymbal(UUID cymbalId) {
    requireCymbal(cymbalId);
    List<Expense> expenses = pricing.expensesOf(cymbalId);
    Money asking = sales.asking(cymbalId).orElse(null);
    return new PricingView(
        expenses,
        pricing.rules().stream()
            .map(rules ->
                market(rules, bought(cymbalId, rules.market().currency()), expenses, asking))
            .toList(),
        sales.sold(cymbalId).stream().map(sold -> sold(cymbalId, sold, expenses)).toList());
  }

  /**
   * The same for a cymbal that is not registered yet.
   *
   * @param paid null when nothing is known about it
   */
  MarketView ofDraft(Paid paid, Market market) {
    return market(rules(market), purchases(paid), List.of(), null);
  }

  /** What a price would leave, or empty while the cost can't be told. */
  Optional<Profit> tryOut(Paid paid, Money asked) {
    MarketRules rules =
        pricing.rules().stream()
            .filter(each -> each.market().currency().equals(asked.currency()))
            .findFirst()
            .orElseThrow();
    Money cost = cost(purchases(paid), asked.currency(), List.of()).total();
    return Optional.ofNullable(cost)
        .map(known -> Profit.of(asked, known.amount(), rules.costsAt(asked.amount())));
  }

  BigDecimal usedPercent(Market market) {
    return rules(market).usedPercent();
  }

  private static List<Purchase> purchases(Paid paid) {
    return paid == null
        ? List.of()
        : List.of(
            new Purchase(paid.acquiredOn(), paid.total(), paid.complete(), null, null, null, null));
  }

  /** What another price would leave. Nothing is saved. */
  public Profit tryOut(UUID cymbalId, Market market, BigDecimal price) {
    requireCymbal(cymbalId);
    Money asked = new Money(price, market.currency());
    if (asked.amount().signum() == 0) {
      throw new RuleViolationException("price_zero", "The price must be more than zero");
    }
    Money cost =
        cost(bought(cymbalId, market.currency()), market.currency(), pricing.expensesOf(cymbalId))
            .total();
    if (cost == null) {
      throw new RuleViolationException(
          "cost_unknown", "What this cymbal cost is not known, so there is no profit to calculate");
    }
    return Profit.of(asked, cost.amount(), rules(market).costsAt(asked.amount()));
  }

  /**
   * What prices would leave of something that isn't bought yet. Nothing is saved.
   *
   * @param cost delivered, in the currency of the market
   */
  public Prospect prospect(Market market, BigDecimal cost, List<BigDecimal> prices) {
    MarketRules rules = rules(market);
    Money paid = new Money(cost, market.currency());
    List<Money> asked = prices.stream().map(each -> new Money(each, market.currency())).toList();
    if (asked.stream().anyMatch(each -> each.amount().signum() == 0)) {
      throw new RuleViolationException("price_zero", "The price must be more than zero");
    }
    return new Prospect(
        asked.stream()
            .map(each -> Profit.of(each, paid.amount(), rules.costsAt(each.amount())))
            .toList(),
        rules.lowestPrice(paid.amount()).orElse(null));
  }

  public UUID spend(UUID cymbalId, LocalDate spentOn, String purpose, Money amount) {
    requireCymbal(cymbalId);
    Expense expense =
        new Expense(UUID.randomUUID(), cymbalId, spentOn, purpose, amount, clock.instant());
    pricing.add(expense);
    return expense.id();
  }

  public void removeExpense(UUID id) {
    if (!pricing.removeExpense(id, clock.instant())) {
      throw new NotFoundException("expense_not_found", "Expense not found");
    }
  }

  public List<MarketRules> rules() {
    return pricing.rules();
  }

  public void save(MarketRules rules) {
    pricing.save(rules);
  }

  private MarketRules rules(Market market) {
    return pricing.rules().stream()
        .filter(each -> each.market() == market)
        .findFirst()
        .orElseThrow();
  }

  private List<Purchase> bought(UUID cymbalId, String currency) {
    return purchases.purchasesOf(cymbalId, currency);
  }

  private MarketView market(
      MarketRules rules, List<Purchase> bought, List<Expense> expenses, Money asking) {
    String currency = rules.market().currency();
    TotalCost cost = cost(bought, currency, expenses);
    Money here = asking != null && asking.currency().equals(currency) ? asking : null;
    return new MarketView(
        rules.market(),
        currency,
        cost,
        rules,
        here,
        here == null || cost.total() == null
            ? null
            : Profit.of(here, cost.total().amount(), rules.costsAt(here.amount())),
        cost.total() == null ? null : rules.lowestPrice(cost.total().amount()).orElse(null));
  }

  private SoldView sold(UUID cymbalId, Sold sold, List<Expense> expenses) {
    TotalCost cost =
        cost(bought(cymbalId, sold.price().currency()), sold.price().currency(), expenses);
    return new SoldView(
        sold.soldOn(),
        sold.price(),
        cost,
        cost.total() == null
            ? null
            : Profit.of(
                sold.price(),
                cost.total().amount(),
                new SellingCosts(sold.fees(), sold.shipping(), sold.otherCosts())));
  }

  private TotalCost cost(List<Purchase> bought, String currency, List<Expense> expenses) {
    List<CostLine> lines = new ArrayList<>();
    for (Purchase each : bought) {
      lines.add(
          each.converted() == null
              ? line(null, each.total(), each.acquiredOn(), currency)
              : new CostLine(
                  null,
                  each.total(),
                  each.converted(),
                  each.rate(),
                  each.rateDate(),
                  each.rateSource()));
    }
    for (Expense each : expenses) {
      lines.add(line(each.purpose(), each.amount(), each.spentOn(), currency));
    }
    boolean known =
        !bought.isEmpty() && lines.stream().map(CostLine::converted).allMatch(Objects::nonNull);
    return new TotalCost(
        known
            ? new Money(
                lines.stream()
                    .map(each -> each.converted().amount())
                    .reduce(BigDecimal.ZERO, BigDecimal::add),
                currency)
            : null,
        bought.stream().allMatch(Purchase::complete),
        lines);
  }

  /** Without a day the rate of today is used, and its date is shown. */
  private CostLine line(String purpose, Money amount, LocalDate day, String currency) {
    if (amount == null || amount.currency().equals(currency)) {
      return new CostLine(purpose, amount, amount, null, null, null);
    }
    try {
      return rates
          .find(amount.currency(), currency, day == null ? LocalDate.now(clock) : day)
          .map(rate ->
              new CostLine(
                  purpose,
                  amount,
                  amount.convert(rate.rate(), currency),
                  rate.rate(),
                  rate.rateDate(),
                  rate.source()))
          .orElseGet(() -> new CostLine(purpose, amount, null, null, null, null));
    } catch (RuntimeException exception) {
      LOG.warn("No rate from {} to {}: {}", amount.currency(), currency, exception.toString());
      return new CostLine(purpose, amount, null, null, null, null);
    }
  }

  private void requireCymbal(UUID cymbalId) {
    if (cymbals.find(cymbalId).isEmpty()) {
      throw new NotFoundException("cymbal_not_found", "Cymbal not found");
    }
  }
}
