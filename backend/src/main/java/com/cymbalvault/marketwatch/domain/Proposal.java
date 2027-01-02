package com.cymbalvault.marketwatch.domain;

import com.cymbalvault.shared.domain.ConflictException;
import com.cymbalvault.shared.domain.RuleViolationException;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * The offer that the owner sent to the seller on the marketplace, as the owner says. The vault only
 * takes note of it: it sends nothing and hears nothing from the marketplace. The latest one counts.
 */
public record Proposal(
    UUID offerId,
    BigDecimal amount,
    String currency,
    Instant sentAt,
    Answer answer,
    Instant answeredAt) {

  public enum Answer {
    WAITING,
    ACCEPTED,
    DECLINED
  }

  private static final BigDecimal LIMIT = new BigDecimal("1000000000");

  /** An offer is made in the currency of the listing, and below its price. */
  public static Proposal sent(DiscoveredOffer offer, BigDecimal amount, Instant now) {
    checkAmount(amount);
    Listing listing = offer.listing();
    if (listing == null || listing.currency() == null) {
      throw new RuleViolationException(
          "scout_offer_no_price", "The price of the listing is not known. Check it again first");
    }
    if (listing.price() != null && amount.compareTo(listing.price()) >= 0) {
      throw new RuleViolationException(
          "scout_offer_too_high", "An offer has to be below the asking price");
    }
    return new Proposal(offer.id(), amount, listing.currency(), now, Answer.WAITING, null);
  }

  public static void checkAmount(BigDecimal amount) {
    if (amount == null
        || amount.signum() <= 0
        || amount.compareTo(LIMIT) >= 0
        || amount.stripTrailingZeros().scale() > 2) {
      throw new RuleViolationException(
          "scout_offer_amount", "The offer must be an amount above zero");
    }
  }

  public Proposal answered(boolean accepted, Instant now) {
    if (answer != Answer.WAITING) {
      throw new ConflictException("scout_offer_answered", "This offer has its answer already");
    }
    return new Proposal(
        offerId, amount, currency, sentAt, accepted ? Answer.ACCEPTED : Answer.DECLINED, now);
  }
}
