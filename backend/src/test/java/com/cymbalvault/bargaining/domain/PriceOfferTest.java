package com.cymbalvault.bargaining.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cymbalvault.shared.domain.DomainException;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class PriceOfferTest {

  private static final Instant NOW = Instant.parse("2027-01-04T18:00:00Z");
  private static final OfferRules RULES = new OfferRules(true, 70);

  private static PriceOffer offer(String amount) {
    return PriceOffer.make(
        UUID.randomUUID(),
        UUID.randomUUID(),
        UUID.randomUUID(),
        "Zildjian A Custom Crash 18\"",
        new BigDecimal("3000.00"),
        "MXN",
        new BigDecimal(amount),
        "  ¿Lo dejas en menos?  ",
        RULES,
        NOW);
  }

  private static String code(Runnable action) {
    try {
      action.run();
    } catch (DomainException exception) {
      return exception.code();
    }
    return "none";
  }

  @Test
  void anOfferIsBelowThePriceAndAboveTheLowest() {
    PriceOffer offer = offer("2800");
    assertThat(offer.state()).isEqualTo(OfferState.PENDING);
    assertThat(offer.amount()).isEqualByComparingTo("2800");
    assertThat(offer.message()).isEqualTo("¿Lo dejas en menos?");
    assertThat(offer.expiresAt()).isEqualTo(NOW.plus(OfferRules.ANSWER_WITHIN));

    assertThat(code(() -> offer("2100"))).as("exactly 70 percent").isEqualTo("none");
    assertThat(code(() -> offer("2099"))).isEqualTo("offer_too_low");
    assertThat(code(() -> offer("3000"))).isEqualTo("offer_not_below_price");
    assertThat(code(() -> offer("3100"))).isEqualTo("offer_not_below_price");
    assertThat(code(() -> offer("0"))).isEqualTo("offer_amount_invalid");
    assertThat(code(() -> offer("-5"))).isEqualTo("offer_amount_invalid");
    assertThat(code(() -> offer("2800.50"))).isEqualTo("offer_amount_whole");
    assertThat(code(() -> offer("2800.00"))).as("zero cents are whole").isEqualTo("none");
  }

  @Test
  void theLowestIsRoundedUp() {
    assertThat(new OfferRules(true, 70).lowest(new BigDecimal("2999")))
        .isEqualByComparingTo("2100");
    assertThat(new OfferRules(true, 85).lowest(new BigDecimal("1000"))).isEqualByComparingTo("850");
    assertThatThrownBy(() -> new OfferRules(true, 100)).isInstanceOf(DomainException.class);
    assertThatThrownBy(() -> new OfferRules(true, 0)).isInstanceOf(DomainException.class);
  }

  @Test
  void theShopAcceptsAndThePriceHoldsForAWeek() {
    Instant later = NOW.plus(Duration.ofHours(5));
    PriceOffer accepted = offer("2800").accept("owner", "¡Trato hecho!", later);
    assertThat(accepted.state()).isEqualTo(OfferState.ACCEPTED);
    assertThat(accepted.agreed()).isEqualByComparingTo("2800");
    assertThat(accepted.reply()).isEqualTo("¡Trato hecho!");
    assertThat(accepted.answeredBy()).isEqualTo("owner");
    assertThat(accepted.expiresAt()).isEqualTo(later.plus(OfferRules.AGREED_FOR));
    assertThat(code(() -> accepted.decline("owner", null, later))).isEqualTo("offer_not_waiting");
    assertThat(code(() -> accepted.withdraw(later))).isEqualTo("offer_closed");

    assertThat(accepted.due(accepted.expiresAt().minusSeconds(1))).isFalse();
    assertThat(accepted.due(accepted.expiresAt())).isTrue();
    assertThat(accepted.runOut().state()).isEqualTo(OfferState.LAPSED);
  }

  @Test
  void theShopCountersBetweenTheOfferAndThePrice() {
    PriceOffer offer = offer("2500");
    assertThat(code(() -> offer.counter(new BigDecimal("2500"), "owner", null, NOW)))
        .isEqualTo("counter_out_of_range");
    assertThat(code(() -> offer.counter(new BigDecimal("3000"), "owner", null, NOW)))
        .isEqualTo("counter_out_of_range");

    PriceOffer countered = offer.counter(new BigDecimal("2800"), "owner", "", NOW);
    assertThat(countered.state()).isEqualTo(OfferState.COUNTERED);
    assertThat(countered.reply()).isNull();
    assertThat(countered.expiresAt()).isEqualTo(NOW.plus(OfferRules.COUNTER_WITHIN));
    assertThat(code(() -> countered.accept("owner", null, NOW))).isEqualTo("offer_not_waiting");

    PriceOffer taken = countered.takeCounter(NOW);
    assertThat(taken.state()).isEqualTo(OfferState.ACCEPTED);
    assertThat(taken.agreed()).isEqualByComparingTo("2800");
    assertThat(taken.amount()).as("what the client offered").isEqualByComparingTo("2500");

    assertThat(countered.withdraw(NOW).state()).isEqualTo(OfferState.WITHDRAWN);
    assertThat(countered.withdraw(NOW).agreed()).isNull();
  }

  @Test
  void whatNobodyAnswersExpires() {
    PriceOffer offer = offer("2800");
    assertThat(offer.due(NOW)).isFalse();
    assertThat(offer.due(offer.expiresAt())).isTrue();
    assertThat(offer.runOut().state()).isEqualTo(OfferState.EXPIRED);
    PriceOffer declined = offer.decline("owner", null, NOW);
    assertThat(declined.state()).isEqualTo(OfferState.DECLINED);
    assertThat(declined.due(NOW.plus(Duration.ofDays(30)))).isFalse();
  }
}
