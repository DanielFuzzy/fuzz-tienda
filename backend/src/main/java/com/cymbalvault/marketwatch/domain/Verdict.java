package com.cymbalvault.marketwatch.domain;

import com.cymbalvault.shared.domain.Money;
import com.cymbalvault.shared.domain.RuleViolationException;
import com.cymbalvault.shared.domain.Text;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Collections;
import java.util.EnumSet;
import java.util.Locale;
import java.util.Set;

/**
 * Whether an offer is a good deal, as the owner judged it. Everything here is the owner's own, so
 * it may be kept and learned from when the content of the provider may not.
 *
 * @param item what it is, in the owner's words
 * @param most the most the owner would pay for it with everything included, or null
 */
public record Verdict(
    boolean good,
    Set<VerdictReason> reasons,
    String item,
    BigDecimal most,
    String currency,
    Instant judgedAt) {

  private static final BigDecimal LIMIT = new BigDecimal("1000000000");

  public Verdict {
    EnumSet<VerdictReason> sorted = EnumSet.noneOf(VerdictReason.class);
    if (reasons != null) {
      sorted.addAll(reasons);
    }
    for (VerdictReason reason : sorted) {
      if (!reason.speaksFor(good)) {
        throw new RuleViolationException(
            "scout_verdict_reason", "A reason doesn't fit what you decided");
      }
    }
    reasons = Collections.unmodifiableSet(sorted);
    item = Text.optional(item, "What it is", 200);
    if (most == null) {
      currency = null;
    } else {
      if (most.signum() <= 0
          || most.compareTo(LIMIT) >= 0
          || most.stripTrailingZeros().scale() > 2) {
        throw new RuleViolationException(
            "scout_verdict_most", "The most you would pay must be an amount above zero");
      }
      currency = Text.optional(currency, "Currency", 3);
      if (currency == null) {
        throw new RuleViolationException(
            "scout_currency_required", "Choose the currency of the prices");
      }
      currency = currency.toUpperCase(Locale.ROOT);
      Money.currency(currency);
    }
  }
}
