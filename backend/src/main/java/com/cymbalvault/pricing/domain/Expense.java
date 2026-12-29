package com.cymbalvault.pricing.domain;

import com.cymbalvault.shared.domain.Money;
import com.cymbalvault.shared.domain.RuleViolationException;
import com.cymbalvault.shared.domain.Text;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Objects;
import java.util.UUID;

/** What was spent on a cymbal after buying it, such as a repair. */
public record Expense(
    UUID id, UUID cymbalId, LocalDate spentOn, String purpose, Money amount, Instant recordedAt) {

  public Expense {
    Objects.requireNonNull(spentOn);
    purpose = Text.required(purpose, "Purpose", 200);
    if (amount.amount().signum() == 0) {
      throw new RuleViolationException("price_zero", "The price must be more than zero");
    }
  }
}
