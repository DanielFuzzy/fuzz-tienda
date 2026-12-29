package com.cymbalvault.pricing.domain;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface PricingRepository {

  void add(Expense expense);

  /** Returns false when there is no such expense. */
  boolean removeExpense(UUID id, Instant now);

  /** Oldest first. */
  List<Expense> expensesOf(UUID cymbalId);

  /** One for each market, also for those the owner has not said anything about. */
  List<MarketRules> rules();

  void save(MarketRules rules);
}
