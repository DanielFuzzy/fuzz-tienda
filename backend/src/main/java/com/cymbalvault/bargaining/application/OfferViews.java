package com.cymbalvault.bargaining.application;

import com.cymbalvault.bargaining.domain.OfferRules;
import com.cymbalvault.bargaining.domain.OfferState;
import com.cymbalvault.bargaining.domain.PriceOffer;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** What the pages get to see of offers. */
public final class OfferViews {

  /**
   * An offer as the client who made it sees it. Who answered for the shop stays with the shop.
   *
   * @param expiresAt until when it waits, or until when the agreed price holds
   */
  public record ClientOffer(
      UUID id,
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
      Instant expiresAt) {

    static ClientOffer of(PriceOffer offer) {
      return new ClientOffer(
          offer.id(),
          offer.cymbalId(),
          offer.cymbalName(),
          offer.asked(),
          offer.currency(),
          offer.amount(),
          offer.message(),
          offer.state(),
          offer.counter(),
          offer.reply(),
          offer.agreed(),
          offer.createdAt(),
          offer.answeredAt(),
          offer.expiresAt());
    }
  }

  /**
   * An offer as the admins see it, with who made it.
   *
   * @param clientEmail empty when the account is gone
   * @param fixedPrice whether the cymbal takes no more offers
   * @param version to send back with an answer
   */
  public record ShopOffer(
      UUID id,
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
      String clientName,
      String clientEmail,
      boolean fixedPrice,
      int version) {}

  /**
   * The rules, with the times and limits that come with them.
   *
   * @param answerDays how long the shop has to answer
   * @param counterDays how long the client has to take the shop's price
   * @param agreedDays how long an agreed price holds
   */
  public record Rules(
      boolean enabled,
      int minimumPercent,
      long answerDays,
      long counterDays,
      long agreedDays,
      int triesPerCymbal,
      int openAtOnce) {

    static Rules of(OfferRules rules) {
      return new Rules(
          rules.enabled(),
          rules.minimumPercent(),
          OfferRules.ANSWER_WITHIN.toDays(),
          OfferRules.COUNTER_WITHIN.toDays(),
          OfferRules.AGREED_FOR.toDays(),
          OfferRules.TRIES_PER_CYMBAL,
          OfferRules.OPEN_AT_ONCE);
    }
  }

  /**
   * Whether a cymbal takes offers now, for its page in the shop.
   *
   * @param open whether the button is shown
   * @param answerDays how long the shop takes to answer at most
   */
  public record Openness(boolean open, long answerDays) {}

  private OfferViews() {}
}
