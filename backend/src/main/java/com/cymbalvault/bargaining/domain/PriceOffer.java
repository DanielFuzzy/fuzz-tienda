package com.cymbalvault.bargaining.domain;

import com.cymbalvault.shared.domain.ConflictException;
import com.cymbalvault.shared.domain.RuleViolationException;
import com.cymbalvault.shared.domain.Text;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * A price that a client proposes for one used cymbal, and what became of it. Every change gives a
 * new value, and the version guards against two admins answering at once.
 *
 * @param cymbalName what the cymbal was called when the offer came
 * @param asked what the shop asked then, in {@code currency}
 * @param amount what the client offers
 * @param message what the client wrote along, or null
 * @param counter the shop's own price, or null
 * @param reply what the shop wrote along with its answer, or null
 * @param agreed the price both agree on, only once accepted
 * @param answeredBy who answered for the shop, or null
 * @param expiresAt until when an open offer waits, or until when the agreed price holds
 */
public record PriceOffer(
    UUID id,
    UUID accountId,
    UUID cymbalId,
    String cymbalName,
    BigDecimal asked,
    String currency,
    BigDecimal amount,
    String message,
    OfferState state,
    BigDecimal counter,
    String reply,
    BigDecimal agreed,
    Instant createdAt,
    Instant answeredAt,
    String answeredBy,
    Instant expiresAt,
    int version) {

  public static final int LONGEST_MESSAGE = 500;

  /** A new offer, checked against the price that is asked right now and the rules of the shop. */
  public static PriceOffer make(
      UUID id,
      UUID accountId,
      UUID cymbalId,
      String cymbalName,
      BigDecimal asked,
      String currency,
      BigDecimal amount,
      String message,
      OfferRules rules,
      Instant now) {
    BigDecimal offered = whole(amount);
    if (offered.compareTo(asked) >= 0) {
      throw new RuleViolationException(
          "offer_not_below_price", "An offer is below the price. At the price, just buy it");
    }
    BigDecimal lowest = rules.lowest(asked);
    if (offered.compareTo(lowest) < 0) {
      throw new RuleViolationException(
          "offer_too_low", "The shop takes offers from " + lowest.toPlainString() + " " + currency);
    }
    return new PriceOffer(
        id,
        accountId,
        cymbalId,
        cymbalName,
        asked,
        currency,
        offered,
        Text.optional(message, "The message", LONGEST_MESSAGE),
        OfferState.PENDING,
        null,
        null,
        null,
        now,
        null,
        null,
        now.plus(OfferRules.ANSWER_WITHIN),
        0);
  }

  /** The shop takes the client's price. */
  public PriceOffer accept(String by, String note, Instant now) {
    require(OfferState.PENDING);
    Instant end = now.plus(OfferRules.AGREED_FOR);
    return answered(OfferState.ACCEPTED, null, amount, by, note, now, end);
  }

  public PriceOffer decline(String by, String note, Instant now) {
    require(OfferState.PENDING);
    return answered(OfferState.DECLINED, null, null, by, note, now, now);
  }

  /** The shop names a price between the offer and what it asks. */
  public PriceOffer counter(BigDecimal price, String by, String note, Instant now) {
    require(OfferState.PENDING);
    BigDecimal proposed = whole(price);
    if (proposed.compareTo(amount) <= 0 || proposed.compareTo(asked) >= 0) {
      throw new RuleViolationException(
          "counter_out_of_range", "The shop's price is above the offer and below the price asked");
    }
    Instant end = now.plus(OfferRules.COUNTER_WITHIN);
    return answered(OfferState.COUNTERED, proposed, null, by, note, now, end);
  }

  /** The client takes the shop's price. */
  public PriceOffer takeCounter(Instant now) {
    require(OfferState.COUNTERED);
    return with(OfferState.ACCEPTED, counter, now.plus(OfferRules.AGREED_FOR));
  }

  /** The client takes the offer back, or says no to the shop's price. */
  public PriceOffer withdraw(Instant now) {
    if (!state.open()) {
      throw new ConflictException("offer_closed", "This offer is closed already");
    }
    return with(OfferState.WITHDRAWN, null, now);
  }

  /** The client has paid. */
  public PriceOffer buy(Instant now) {
    require(OfferState.ACCEPTED);
    return with(OfferState.BOUGHT, agreed, now);
  }

  /** Whether time ran out for what it waits for. */
  public boolean due(Instant now) {
    return (state.open() || state == OfferState.ACCEPTED) && !now.isBefore(expiresAt);
  }

  /** Once time ran out. */
  public PriceOffer runOut() {
    OfferState next = state == OfferState.ACCEPTED ? OfferState.LAPSED : OfferState.EXPIRED;
    return with(next, agreed, expiresAt);
  }

  private void require(OfferState expected) {
    if (state != expected) {
      throw new ConflictException(
          "offer_not_waiting", "This offer is not waiting for that answer any more");
    }
  }

  /** The shop's answer, which lasts until {@code end}. */
  private PriceOffer answered(
      OfferState next,
      BigDecimal counterPrice,
      BigDecimal agreedPrice,
      String by,
      String note,
      Instant now,
      Instant end) {
    return new PriceOffer(
        id,
        accountId,
        cymbalId,
        cymbalName,
        asked,
        currency,
        amount,
        message,
        next,
        counterPrice,
        Text.optional(note, "The answer", LONGEST_MESSAGE),
        agreedPrice,
        createdAt,
        now,
        by,
        end,
        version);
  }

  private PriceOffer with(OfferState next, BigDecimal agreedPrice, Instant end) {
    return new PriceOffer(
        id,
        accountId,
        cymbalId,
        cymbalName,
        asked,
        currency,
        amount,
        message,
        next,
        counter,
        reply,
        agreedPrice,
        createdAt,
        answeredAt,
        answeredBy,
        end,
        version);
  }

  /** Whole units, as people haggle. */
  private static BigDecimal whole(BigDecimal price) {
    if (price == null || price.signum() <= 0) {
      throw new RuleViolationException("offer_amount_invalid", "Enter an amount above zero");
    }
    BigDecimal plain = price.stripTrailingZeros();
    if (plain.scale() > 0) {
      throw new RuleViolationException(
          "offer_amount_whole", "Offers are in whole pesos or dollars");
    }
    if (plain.precision() - plain.scale() > 10) {
      throw new RuleViolationException("offer_amount_too_big", "This amount is too big");
    }
    return plain.setScale(2);
  }
}
