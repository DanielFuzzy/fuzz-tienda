package com.cymbalvault.bargaining.domain;

import com.cymbalvault.shared.domain.RuleViolationException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;

/**
 * What the admins decide about offers. Off at first, because the shop has to want haggling.
 *
 * @param enabled whether clients see the button at all
 * @param minimumPercent the lowest offer, as a share of the price that is asked
 */
public record OfferRules(boolean enabled, int minimumPercent) {

  public static final OfferRules FIRST = new OfferRules(false, 70);

  /** How long the shop has to answer an offer. */
  public static final Duration ANSWER_WITHIN = Duration.ofDays(3);

  /** How long the client has to take the shop's price. */
  public static final Duration COUNTER_WITHIN = Duration.ofDays(3);

  /** How long an agreed price holds, so that the client can pay. */
  public static final Duration AGREED_FOR = Duration.ofDays(7);

  /** Offers of one client on one cymbal, ever. Then the price is the price. */
  public static final int TRIES_PER_CYMBAL = 3;

  /** Offers of one client that wait at the same time, so that nobody fills the inbox. */
  public static final int OPEN_AT_ONCE = 10;

  public OfferRules {
    if (minimumPercent < 1 || minimumPercent > 99) {
      throw new RuleViolationException(
          "offer_minimum_invalid", "The lowest offer is between 1 and 99 percent of the price");
    }
  }

  /** In whole units, rounded up, so that an offer of exactly this much is fine. */
  public BigDecimal lowest(BigDecimal asked) {
    return asked
        .multiply(BigDecimal.valueOf(minimumPercent))
        .divide(BigDecimal.valueOf(100), 0, RoundingMode.CEILING);
  }
}
