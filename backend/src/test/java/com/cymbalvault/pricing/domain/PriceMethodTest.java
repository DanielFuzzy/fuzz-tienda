package com.cymbalvault.pricing.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cymbalvault.pricing.domain.Evidence.Source;
import com.cymbalvault.pricing.domain.Evidence.Use;
import com.cymbalvault.pricing.domain.PriceSuggestion.Confidence;
import com.cymbalvault.pricing.domain.PriceSuggestion.Inputs;
import com.cymbalvault.pricing.domain.PriceSuggestion.Reason;
import com.cymbalvault.shared.domain.RuleViolationException;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class PriceMethodTest {

  private static final Instant NOW = Instant.parse("2026-06-01T12:00:00Z");
  private static final LocalDate MAY = LocalDate.of(2026, 5, 1);
  private static final Inputs GOOD = inputs("GOOD", 0, 0, null, null, "500", null);

  private final PriceMethod method =
      new PriceMethod(List.of("MINT", "EXCELLENT", "VERY_GOOD", "GOOD", "FAIR", "POOR"));

  private static BigDecimal n(String value) {
    return value == null ? null : new BigDecimal(value);
  }

  private static Inputs inputs(
      String grade,
      int defects,
      int forSale,
      String offered,
      LocalDate since,
      String cost,
      String target) {
    return new Inputs(
        "meinl", grade, defects, forSale, forSale, n(offered), since, n(cost), n(target), n("70"));
  }

  private static Evidence price(PriceKind kind, String price, String grade, LocalDate day) {
    return new Evidence(
        Source.ENTERED, kind, "Ride " + price, null, n(price), grade, day, Use.COUNTED);
  }

  private static Evidence sold(String price) {
    return price(PriceKind.SOLD, price, "GOOD", MAY);
  }

  private static Evidence asked(String price) {
    return price(PriceKind.ASKED, price, "GOOD", MAY);
  }

  private PriceSuggestion suggest(Inputs inputs, Evidence... evidence) {
    return method.suggest(UUID.randomUUID(), Market.MEXICO, List.of(evidence), inputs, NOW);
  }

  @Test
  void onlyWithoutASinglePriceThereIsNone() {
    PriceSuggestion nothing = suggest(GOOD);
    assertThat(nothing.hasPrice()).isFalse();
    assertThat(nothing.isMakeshift()).isTrue();
    assertThat(nothing.confidence()).isNull();
    assertThat(nothing.reasons()).containsExactly(Reason.TOO_LITTLE_EVIDENCE);
    assertThatThrownBy(() -> PriceDecision.on(nothing, PriceDecision.Kind.ACCEPTED, null, NOW))
        .isInstanceOf(RuleViolationException.class);
  }

  @Test
  void oneOrTwoPricesOfTheModelAreBetterThanNone() {
    PriceSuggestion suggestion =
        suggest(
            GOOD,
            sold("1000"),
            asked("1200"),
            web(Source.WEB, PriceKind.NEW, "4000", null),
            web(Source.WEB_SIMILAR, PriceKind.NEW, "9000", null));
    assertThat(suggestion.price()).isEqualByComparingTo("1100");
    assertThat(suggestion.confidence()).isEqualTo(Confidence.LOW);
    assertThat(suggestion.isMakeshift()).isTrue();
    assertThat(suggestion.reasons())
        .containsExactly(Reason.ASKING_PRICES_COUNTED, Reason.FEW_PRICES);
  }

  @Test
  void withoutUsedOnesItIsAPartOfTheNewPrice() {
    PriceSuggestion suggestion =
        suggest(
            GOOD,
            web(Source.WEB, PriceKind.NEW, "4000", null),
            web(Source.WEB_SIMILAR, PriceKind.ASKED, "900", null));
    assertThat(suggestion.price()).isEqualByComparingTo("2800");
    assertThat(suggestion.confidence()).isEqualTo(Confidence.LOW);
    assertThat(suggestion.reasons()).containsExactly(Reason.PART_OF_NEW_PRICE);
    assertThat(suggestion.evidence())
        .extracting(Evidence::use)
        .containsExactlyInAnyOrder(Use.PART_OF_NEW, Use.OTHER_MODEL);
  }

  @Test
  void otherwiseTheClosestThatExistsStandsIn() {
    Evidence similar = web(Source.WEB_SIMILAR, PriceKind.ASKED, "1500", null);
    Evidence similarNew = web(Source.WEB_SIMILAR, PriceKind.NEW, "3000", null);
    Evidence mint = web(Source.WEB, PriceKind.ASKED, "3500", "MINT");
    Evidence related =
        new Evidence(
            Source.RELATED_SALE,
            PriceKind.SOLD,
            "Another ride",
            null,
            n("800"),
            null,
            LocalDate.of(2020, 1, 1),
            Use.COUNTED);

    PriceSuggestion fromSimilar = suggest(GOOD, related, mint, similarNew, similar);
    assertThat(fromSimilar.price()).isEqualByComparingTo("1500");
    assertThat(fromSimilar.reasons()).contains(Reason.SIMILAR_COUNTED, Reason.FEW_PRICES);

    PriceSuggestion fromSimilarNew = suggest(GOOD, related, mint, similarNew);
    assertThat(fromSimilarNew.price()).isEqualByComparingTo("2100");
    assertThat(fromSimilarNew.reasons())
        .containsExactly(Reason.PART_OF_NEW_PRICE, Reason.SIMILAR_COUNTED);

    PriceSuggestion fromMint = suggest(GOOD, related, mint);
    assertThat(fromMint.price()).isEqualByComparingTo("3500");
    assertThat(fromMint.reasons()).contains(Reason.OTHER_CONDITION_COUNTED);

    PriceSuggestion fromRelated = suggest(GOOD, related, related, related);
    assertThat(fromRelated.price()).isEqualByComparingTo("800");
    assertThat(fromRelated.confidence()).isEqualTo(Confidence.LOW);
    assertThat(fromRelated.reasons())
        .containsExactly(Reason.FROM_RELATED_SALES, Reason.OLDER_SALES_COUNTED);
  }

  @Test
  void salesPushAskingPricesAside() {
    PriceSuggestion suggestion =
        suggest(GOOD, sold("1000"), sold("1200"), asked("3000"), asked("4000"), asked("5000"));
    assertThat(suggestion.price()).isEqualByComparingTo("1100");
    assertThat(suggestion.lowest()).isEqualByComparingTo("1000");
    assertThat(suggestion.highest()).isEqualByComparingTo("1200");
    assertThat(suggestion.confidence()).isEqualTo(Confidence.MEDIUM);
    assertThat(suggestion.reasons()).containsExactly(Reason.FROM_SALES, Reason.OTHERS_ASK_MORE);
    assertThat(suggestion.evidence())
        .filteredOn(each -> each.kind() == PriceKind.ASKED)
        .allMatch(each -> each.use() == Use.ONLY_ASKED);
  }

  @Test
  void aPriceFromSalesIsNotAboveWhatOthersAskNow() {
    PriceSuggestion capped =
        suggest(GOOD, sold("2000"), sold("2400"), asked("1700"), asked("1800"), asked("2600"));
    assertThat(capped.price()).isEqualByComparingTo("1800");
    assertThat(capped.lowest()).isLessThanOrEqualTo(capped.price());
    assertThat(capped.reasons()).contains(Reason.OTHERS_ASK_LESS);
    // Two offers are too few to say what others ask.
    PriceSuggestion kept = suggest(GOOD, sold("2000"), sold("2400"), asked("1700"), asked("1800"));
    assertThat(kept.price()).isEqualByComparingTo("2200");
    assertThat(kept.reasons()).doesNotContain(Reason.OTHERS_ASK_LESS, Reason.OTHERS_ASK_MORE);
  }

  @Test
  void askingPricesAloneAreOnlyALowConfidence() {
    PriceSuggestion suggestion = suggest(GOOD, asked("1000"), asked("1300"), asked("9000"));
    assertThat(suggestion.price()).isEqualByComparingTo("1300");
    assertThat(suggestion.confidence()).isEqualTo(Confidence.LOW);
    assertThat(suggestion.reasons()).containsExactly(Reason.ASKING_PRICES_COUNTED);
  }

  @Test
  void oldOnesDuplicatesOtherConditionsAndNewOnesDoNotCount() {
    PriceSuggestion suggestion =
        suggest(
            GOOD,
            sold("1000"),
            sold("1000"),
            sold("1200"),
            price(PriceKind.SOLD, "9000", "MINT", MAY),
            price(PriceKind.SOLD, "1100", "VERY_GOOD", MAY),
            price(PriceKind.SOLD, "9100", "GOOD", LocalDate.of(2024, 5, 31)),
            price(PriceKind.NEW, "900", null, MAY));
    assertThat(suggestion.price()).isEqualByComparingTo("1100");
    assertThat(suggestion.evidence())
        .extracting(Evidence::use)
        .containsExactlyInAnyOrder(
            Use.COUNTED,
            Use.DUPLICATE,
            Use.COUNTED,
            Use.OTHER_CONDITION,
            Use.COUNTED,
            Use.TOO_OLD,
            Use.NEW_PRICE);
    assertThat(suggestion.reasons()).contains(Reason.NEW_ONE_IS_CHEAPER);
  }

  @Test
  void olderSalesStandInForMissingRecentOnesWithALowConfidence() {
    LocalDate longAgo = LocalDate.of(2023, 4, 1);
    PriceSuggestion suggestion =
        suggest(
            GOOD,
            sold("2300"),
            price(PriceKind.SOLD, "2600", "GOOD", longAgo),
            price(PriceKind.SOLD, "2500", null, longAgo),
            price(PriceKind.SOLD, "9000", "MINT", longAgo),
            price(PriceKind.ASKED, "4000", "GOOD", longAgo),
            asked("3500"));
    assertThat(suggestion.price()).isEqualByComparingTo("2500");
    assertThat(suggestion.confidence()).isEqualTo(Confidence.LOW);
    assertThat(suggestion.reasons()).containsExactly(Reason.FROM_SALES, Reason.OLDER_SALES_COUNTED);
    assertThat(suggestion.evidence())
        .extracting(Evidence::use)
        .containsExactlyInAnyOrder(
            Use.COUNTED,
            Use.COUNTED,
            Use.COUNTED,
            Use.OTHER_CONDITION,
            Use.TOO_OLD,
            Use.ONLY_ASKED);
  }

  @Test
  void manyOlderSalesStillGiveOnlyALowConfidence() {
    Evidence[] older =
        List.of("2300", "2400", "2500", "2600").stream()
            .map(each -> price(PriceKind.SOLD, each, "GOOD", LocalDate.of(2023, 4, 1)))
            .toArray(Evidence[]::new);
    assertThat(suggest(GOOD, older).confidence()).isEqualTo(Confidence.LOW);
  }

  @Test
  void oneOlderSaleAloneIsBetterThanNothing() {
    PriceSuggestion suggestion =
        suggest(GOOD, price(PriceKind.SOLD, "2300", "GOOD", LocalDate.of(2023, 4, 1)));
    assertThat(suggestion.price()).isEqualByComparingTo("2300");
    assertThat(suggestion.confidence()).isEqualTo(Confidence.LOW);
    assertThat(suggestion.reasons()).contains(Reason.FEW_PRICES, Reason.OLDER_SALES_COUNTED);
  }

  @Test
  void twoCymbalsOfOneModelFollowTheirOwnCondition() {
    Evidence[] evidence = {
      price(PriceKind.SOLD, "2000", "MINT", MAY),
      price(PriceKind.SOLD, "2200", "EXCELLENT", MAY),
      price(PriceKind.SOLD, "800", "FAIR", MAY),
      price(PriceKind.SOLD, "600", "POOR", MAY)
    };
    assertThat(suggest(inputs("MINT", 0, 0, null, null, null, null), evidence).price())
        .isEqualByComparingTo("2100");
    assertThat(suggest(inputs("POOR", 0, 0, null, null, null, null), evidence).price())
        .isEqualByComparingTo("700");
  }

  @Test
  void damageLowersTheConfidenceButNotThePrice() {
    PriceSuggestion damaged =
        suggest(inputs("GOOD", 2, 0, null, null, "500", null), sold("1000"), sold("1200"));
    assertThat(damaged.price()).isEqualByComparingTo("1100");
    assertThat(damaged.confidence()).isEqualTo(Confidence.LOW);
    assertThat(damaged.reasons()).contains(Reason.DAMAGE_NOT_PRICED);
  }

  @Test
  void manySalesOfKnownConditionAreAHighConfidence() {
    assertThat(suggest(GOOD, sold("1000"), sold("1100"), sold("1200"), sold("1300")).confidence())
        .isEqualTo(Confidence.HIGH);
  }

  @Test
  void stockAndTimeMoveThePriceOnlyInsideTheRange() {
    PriceSuggestion others =
        suggest(inputs("GOOD", 0, 1, null, null, "500", null), sold("1000"), sold("1200"));
    assertThat(others.price()).isEqualByComparingTo("1050");
    assertThat(others.reasons()).contains(Reason.OTHERS_FOR_SALE);

    LocalDate march = LocalDate.of(2026, 3, 1);
    PriceSuggestion unsold =
        suggest(inputs("GOOD", 0, 0, "700", march, "500", null), sold("1000"), sold("1200"));
    assertThat(unsold.price()).isEqualByComparingTo("1000");
    assertThat(unsold.reasons()).contains(Reason.NOT_SOLD_SO_FAR);
    assertThat(
            suggest(inputs("GOOD", 0, 0, "700", MAY, "500", null), sold("1000"), sold("1200"))
                .price())
        .isEqualByComparingTo("1100");
  }

  @Test
  void whatTheOwnerNeedsIsNamedButDoesNotRaiseThePrice() {
    PriceSuggestion below =
        suggest(inputs("GOOD", 0, 0, null, null, "900", "1500"), sold("1000"), sold("1200"));
    assertThat(below.price()).isEqualByComparingTo("1100");
    assertThat(below.reasons()).contains(Reason.BELOW_TARGET);
    assertThat(
            suggest(inputs("GOOD", 0, 0, null, null, "1500", null), sold("1000"), sold("1200"))
                .reasons())
        .contains(Reason.BELOW_COST);
    assertThat(
            suggest(inputs("GOOD", 0, 0, null, null, null, null), sold("1000"), sold("1200"))
                .reasons())
        .contains(Reason.COST_UNKNOWN);
  }

  private static Evidence web(Source source, PriceKind kind, String price, String grade) {
    // One page that lists several offers.
    return new Evidence(
        source, kind, "Used " + price, "https://market.test/a", n(price), grade, MAY, Use.COUNTED);
  }

  @Test
  void offersFromTheWebArePricedByTheClosestConditions() {
    PriceSuggestion suggestion =
        suggest(
            GOOD,
            web(Source.WEB, PriceKind.ASKED, "2000", "GOOD"),
            web(Source.WEB, PriceKind.ASKED, "2200", "VERY_GOOD"),
            web(Source.WEB, PriceKind.ASKED, "2500", null),
            web(Source.WEB, PriceKind.ASKED, "9000", "MINT"),
            web(Source.WEB, PriceKind.NEW, "5000", null),
            web(Source.WEB_SIMILAR, PriceKind.ASKED, "100", "GOOD"));
    assertThat(suggestion.price()).isEqualByComparingTo("2200");
    assertThat(suggestion.confidence()).isEqualTo(Confidence.LOW);
    assertThat(suggestion.reasons())
        .contains(Reason.ASKING_PRICES_COUNTED)
        .doesNotContain(Reason.SIMILAR_COUNTED);
    assertThat(suggestion.evidence())
        .extracting(Evidence::use)
        .containsExactlyInAnyOrder(
            Use.COUNTED,
            Use.COUNTED,
            Use.COUNTED,
            Use.OTHER_CONDITION,
            Use.NEW_PRICE,
            Use.OTHER_MODEL);
  }

  @Test
  void similarModelsStandInOnlyWhenTheyAreEnough() {
    Evidence own = web(Source.WEB, PriceKind.ASKED, "2000", null);
    Evidence one = web(Source.WEB_SIMILAR, PriceKind.ASKED, "1800", "GOOD");
    Evidence other = web(Source.WEB_SIMILAR, PriceKind.ASKED, "2600", null);
    Evidence brandNew = web(Source.WEB_SIMILAR, PriceKind.NEW, "10", null);

    assertThat(suggest(GOOD, own, one, brandNew).reasons())
        .contains(Reason.FEW_PRICES)
        .doesNotContain(Reason.SIMILAR_COUNTED);
    PriceSuggestion suggestion = suggest(GOOD, own, one, other, brandNew);
    assertThat(suggestion.price()).isEqualByComparingTo("2000");
    assertThat(suggestion.confidence()).isEqualTo(Confidence.LOW);
    assertThat(suggestion.reasons())
        .contains(Reason.SIMILAR_COUNTED)
        .doesNotContain(Reason.NEW_ONE_IS_CHEAPER);

    // The owner's own sales always come first.
    assertThat(suggest(GOOD, own, one, other, sold("1000"), sold("1200")).price())
        .isEqualByComparingTo("1100");
  }
}
