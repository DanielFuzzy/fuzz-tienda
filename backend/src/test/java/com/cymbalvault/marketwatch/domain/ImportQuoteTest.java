package com.cymbalvault.marketwatch.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.cymbalvault.marketwatch.domain.ImportQuote.Box;
import com.cymbalvault.marketwatch.domain.ImportQuote.Outcome;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

/** The rules of Estafeta Members as issue #138 states them. */
class ImportQuoteTest {

  private static final Box EXAMPLE_BOX = box("55", "55", "8");
  private static final Box SMALL_BOX = box("20", "20", "5");

  @Test
  void aRideMadeInTheUnitedStatesGivesTheTotalOfTheExample() {
    ImportQuote quote = ImportQuote.of(usd("200"), usd("25"), 2500, EXAMPLE_BOX, "US");

    assertThat(quote.outcome()).isEqualTo(Outcome.QUOTED);
    assertThat(quote.volumetricKilos()).isEqualByComparingTo("4.84");
    assertThat(quote.salesTax()).isEqualByComparingTo("18.56");
    assertThat(quote.fee()).isEqualByComparingTo("18.00");
    assertThat(quote.importTax()).isEqualByComparingTo("38.00");
    assertThat(quote.iva()).isEqualByComparingTo("2.88");
    assertThat(quote.total()).isEqualByComparingTo("302.44");
    assertThat(quote.salesTaxBase()).isEqualByComparingTo("225.00");
    assertThat(quote.realKilos()).isEqualByComparingTo("2.5");
    assertThat(quote.feeBase()).isEqualByComparingTo("15");
    assertThat(quote.extraKilos()).isEqualByComparingTo("3");
    assertThat(quote.longestCm()).isEqualByComparingTo("55");
    assertThat(quote.girthCm()).isEqualByComparingTo("181");
  }

  @Test
  void aRideMadeElsewhereGivesTheOtherTotalOfTheExample() {
    ImportQuote quote = ImportQuote.of(usd("200"), usd("25"), 2500, EXAMPLE_BOX, "TR");

    assertThat(quote.importTax()).isEqualByComparingTo("67.00");
    assertThat(quote.total()).isEqualByComparingTo("331.44");
  }

  @Test
  void anUnknownCountryOfManufacturePaysTheRateOfWhereItIsSentFrom() {
    assertThat(ImportQuote.of(usd("200"), usd("25"), 2500, EXAMPLE_BOX, null).total())
        .isEqualByComparingTo("302.44");
  }

  @Test
  void canadaCountsAsNorthAmerica() {
    assertThat(ImportQuote.of(usd("200"), usd("25"), 2500, EXAMPLE_BOX, "CA").importTax())
        .isEqualByComparingTo("38.00");
  }

  @Test
  void theFeeIsLowerUpToFiftyDollars() {
    assertThat(ImportQuote.of(usd("50"), null, 500, SMALL_BOX, "US").fee())
        .isEqualByComparingTo("10");
    assertThat(ImportQuote.of(usd("50.01"), null, 500, SMALL_BOX, "US").fee())
        .isEqualByComparingTo("15");
  }

  @Test
  void northAmericanGoodsPayNothingUpToFiftyDollarsAndThenTwoRates() {
    assertThat(ImportQuote.of(usd("50"), null, 500, SMALL_BOX, "US").importTax())
        .isEqualByComparingTo("0");
    assertThat(ImportQuote.of(usd("50.01"), null, 500, SMALL_BOX, "US").importRate())
        .isEqualByComparingTo("0.17");
    assertThat(ImportQuote.of(usd("117"), null, 500, SMALL_BOX, "US").importTax())
        .isEqualByComparingTo("19.89");
    assertThat(ImportQuote.of(usd("117.01"), null, 500, SMALL_BOX, "US").importRate())
        .isEqualByComparingTo("0.19");
    assertThat(ImportQuote.of(usd("40"), null, 500, SMALL_BOX, "DE").importRate())
        .isEqualByComparingTo("0.335");
  }

  @Test
  void theTaxIsOnThePriceAndNeverOnTheShipping() {
    assertThat(ImportQuote.of(usd("75"), usd("40"), 500, SMALL_BOX, null).importTax())
        .isEqualByComparingTo("12.75");
    assertThat(ImportQuote.of(usd("75"), null, 500, SMALL_BOX, null).importTax())
        .isEqualByComparingTo("12.75");
  }

  @Test
  void anUnknownCountryPaysNothingUpToFiftyDollarsEither() {
    assertThat(ImportQuote.of(usd("50"), null, 500, SMALL_BOX, null).importTax())
        .isEqualByComparingTo("0");
    assertThat(ImportQuote.of(usd("50.01"), null, 500, SMALL_BOX, null).importRate())
        .isEqualByComparingTo("0.17");
  }

  @Test
  void aThousandDollarsIsTheMostThatIsQuoted() {
    assertThat(ImportQuote.of(usd("1000"), null, 2000, EXAMPLE_BOX, "US").outcome())
        .isEqualTo(Outcome.QUOTED);
    ImportQuote formal = ImportQuote.of(usd("1000.01"), usd("30"), 2000, EXAMPLE_BOX, "US");
    assertThat(formal.outcome()).isEqualTo(Outcome.ASK_ESTAFETA);
    assertThat(formal.total()).isNull();
  }

  @Test
  void twoKilosAreIncludedAndEveryPartOfAKiloAboveCostsADollar() {
    assertThat(ImportQuote.of(usd("100"), null, 2000, SMALL_BOX, "US").fee())
        .isEqualByComparingTo("15");
    assertThat(ImportQuote.of(usd("100"), null, 2001, SMALL_BOX, "US").fee())
        .isEqualByComparingTo("16");
    assertThat(ImportQuote.of(usd("100"), null, 4000, SMALL_BOX, "US").fee())
        .isEqualByComparingTo("17");
    assertThat(ImportQuote.of(usd("100"), null, 4100, SMALL_BOX, "US").fee())
        .isEqualByComparingTo("18");
  }

  @Test
  void theLargerOfTheRealAndTheVolumetricWeightCounts() {
    ImportQuote light = ImportQuote.of(usd("100"), null, 1000, EXAMPLE_BOX, "US");
    assertThat(light.chargeableKilos()).isEqualByComparingTo("4.84");
    assertThat(light.fee()).isEqualByComparingTo("18");

    ImportQuote heavy = ImportQuote.of(usd("100"), null, 6200, EXAMPLE_BOX, "US");
    assertThat(heavy.chargeableKilos()).isEqualByComparingTo("6.2");
    assertThat(heavy.fee()).isEqualByComparingTo("20");
  }

  @Test
  void withoutAWeightTheBoxDecides() {
    assertThat(ImportQuote.of(usd("200"), usd("25"), null, EXAMPLE_BOX, "US").total())
        .isEqualByComparingTo("302.44");
  }

  @Test
  void unknownShippingIsLeftOutAndNeverCountedAsFree() {
    ImportQuote quote = ImportQuote.of(usd("200"), null, 2500, EXAMPLE_BOX, "US");

    assertThat(quote.shipping()).isNull();
    assertThat(quote.salesTax()).isEqualByComparingTo("16.50");
    assertThat(quote.total()).isEqualByComparingTo("275.38");
  }

  @Test
  void freeShippingToLaredoCountsAsNothing() {
    ImportQuote quote = ImportQuote.of(usd("200"), usd("0"), 2500, EXAMPLE_BOX, "US");
    assertThat(quote.shipping()).isEqualByComparingTo("0");
    assertThat(quote.total()).isEqualByComparingTo("275.38");
  }

  @Test
  void refusesWhatIsTooHeavyOrTooLarge() {
    assertThat(ImportQuote.of(usd("100"), null, 70_001, SMALL_BOX, "US").outcome())
        .isEqualTo(Outcome.TOO_HEAVY);
    assertThat(ImportQuote.of(usd("100"), null, 1000, box("271", "10", "10"), "US").outcome())
        .isEqualTo(Outcome.TOO_LARGE);
    assertThat(ImportQuote.of(usd("100"), null, 1000, box("150", "90", "90"), "US").outcome())
        .as("150 and twice 90 and twice 90 is more than 5 m")
        .isEqualTo(Outcome.TOO_LARGE);
  }

  @Test
  void aBoxIsTheDiameterAndFiveCentimetresSquareAndEightHigh() {
    Box box = Box.forCymbal(new BigDecimal("20"));
    assertThat(box.length()).isEqualByComparingTo("55.8");
    assertThat(box.width()).isEqualByComparingTo("55.8");
    assertThat(box.height()).isEqualByComparingTo("8");
    assertThat(ImportQuote.of(usd("200"), usd("25"), 2500, box, "US").fee())
        .isEqualByComparingTo("18");
  }

  private static BigDecimal usd(String amount) {
    return new BigDecimal(amount);
  }

  private static Box box(String length, String width, String height) {
    return new Box(new BigDecimal(length), new BigDecimal(width), new BigDecimal(height));
  }
}
