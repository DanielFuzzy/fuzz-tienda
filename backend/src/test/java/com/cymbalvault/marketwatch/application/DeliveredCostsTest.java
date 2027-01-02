package com.cymbalvault.marketwatch.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.cymbalvault.collection.api.CymbalWeights;
import com.cymbalvault.currency.api.CurrentRates;
import com.cymbalvault.marketwatch.application.ScoutQueries.OfferRow;
import com.cymbalvault.marketwatch.application.ScoutQueries.SearchWords;
import com.cymbalvault.marketwatch.application.ScoutViews.QuoteView;
import com.cymbalvault.marketwatch.application.ScoutViews.QuoteView.Status;
import com.cymbalvault.marketwatch.domain.Availability;
import com.cymbalvault.marketwatch.domain.BuyingFormat;
import com.cymbalvault.marketwatch.domain.Destination;
import com.cymbalvault.marketwatch.domain.DiscoveredOffer;
import com.cymbalvault.marketwatch.domain.EquipmentCategory;
import com.cymbalvault.marketwatch.domain.EstafetaRates;
import com.cymbalvault.marketwatch.domain.ImportQuote.Box;
import com.cymbalvault.marketwatch.domain.ItemCondition;
import com.cymbalvault.marketwatch.domain.Listing;
import com.cymbalvault.marketwatch.domain.QuoteCorrection;
import com.cymbalvault.marketwatch.domain.ReviewState;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class DeliveredCostsTest {

  private static final LocalDate TODAY = LocalDate.of(2027, 1, 2);
  private static final Box EXAMPLE_BOX =
      new Box(new BigDecimal("55"), new BigDecimal("55"), new BigDecimal("8"));

  private final List<CymbalWeights.Cymbal> estimated = new ArrayList<>();
  private final CymbalWeights weights =
      (cymbal, research) -> {
        estimated.add(cymbal);
        return Optional.of(
            new CymbalWeights.Estimate(
                "CALCULATED", 2200, 2500, 2800, 20, "LOW", false, null, List.of(), List.of()));
      };

  /** Euros and pesos have a rate, pounds don't. */
  private final Map<String, BigDecimal> perDollar =
      Map.of("EUR", new BigDecimal("1.10"), "MXN", new BigDecimal("18.00"));

  private final CurrentRates rates =
      (amount, currency) -> {
        if (currency.equals("MXN") && amount.currency().equals("USD")) {
          return Optional.of(
              new CurrentRates.Converted(amount.convert(perDollar.get("MXN"), "MXN"), TODAY));
        }
        if (currency.equals("USD") && perDollar.containsKey(amount.currency())) {
          return Optional.of(
              new CurrentRates.Converted(
                  amount.convert(perDollar.get(amount.currency()), "USD"), TODAY));
        }
        return Optional.empty();
      };

  private final DeliveredCosts costs = new DeliveredCosts(weights, rates);

  @Test
  void aRideShippedToLaredoIsQuotedWithItsPartsInDollarsAndPesos() {
    QuoteView quote =
        quote(
            listing("Zildjian 20\" A Custom Ride", "200.00", "USD", "25.00"),
            correction(null, null, EXAMPLE_BOX, "US"));

    assertThat(quote.status()).isEqualTo(Status.QUOTED);
    assertThat(quote.total().amount()).isEqualByComparingTo("302.44");
    assertThat(quote.totalInPesos().amount()).isEqualByComparingTo("5443.92");
    assertThat(quote.shipping().amount()).isEqualByComparingTo("25.00");
    assertThat(quote.salesTax().amount()).isEqualByComparingTo("18.56");
    assertThat(quote.fee().amount()).isEqualByComparingTo("18.00");
    assertThat(quote.importTax().amount()).isEqualByComparingTo("38.00");
    assertThat(quote.iva().amount()).isEqualByComparingTo("2.88");
    assertThat(quote.importTaxPercent()).isEqualByComparingTo("19");
    assertThat(quote.diameterInches()).isEqualByComparingTo("20");
    assertThat(quote.diameterFrom()).isEqualTo("TITLE");
    assertThat(quote.type()).isEqualTo("RIDE");
    assertThat(quote.grams()).isEqualTo(2500);
    assertThat(quote.gramsFrom()).isEqualTo("ESTIMATE");
    assertThat(quote.boxFrom()).isEqualTo("OWNER");
    assertThat(quote.withoutShipping()).isFalse();
    assertThat(quote.ratesChecked()).isEqualTo("2026-12");
  }

  @Test
  void withoutTheCountryOfManufactureTheUnitedStatesCountAndTheBoxComesFromTheDiameter() {
    QuoteView quote = quote(listing("Zildjian 20\" A Custom Ride", "200.00", "USD", "25.00"), null);

    assertThat(quote.madeIn()).isNull();
    assertThat(quote.importTaxPercent()).isEqualByComparingTo("19");
    assertThat(quote.boxFrom()).isEqualTo("DIAMETER");
    assertThat(quote.box().length()).isEqualByComparingTo("55.8");
    assertThat(quote.total().amount()).isEqualByComparingTo("302.44");
  }

  @Test
  void aCheapCymbalWhoseTitleSaysMadeInUsaPaysNoImportTax() {
    String title = "Zildjian Planet Z 18\" Crash Ride Cymbal – Made in USA – 1610 Grams – Used";
    QuoteView quote = quote(listing(title, "49.95", "USD", "14.95"), null);

    assertThat(quote.madeIn()).isEqualTo("US");
    assertThat(quote.madeInFrom()).isEqualTo("TITLE");
    assertThat(quote.importTax().amount()).isEqualByComparingTo("0");
    assertThat(quote.total().amount()).isEqualByComparingTo("85.33");
  }

  @Test
  void theOwnerKnowsBetterThanTheTitleWhereItWasMade() {
    QuoteView quote =
        quote(
            listing("Zildjian 20\" Ride made in USA", "200.00", "USD", "25.00"),
            correction(null, null, EXAMPLE_BOX, "TR"));

    assertThat(quote.madeIn()).isEqualTo("TR");
    assertThat(quote.madeInFrom()).isEqualTo("OWNER");
    assertThat(quote.importTaxPercent()).isEqualByComparingTo("33.5");
  }

  @Test
  void shippingForAnotherPlaceIsUnknownAndLeftOut() {
    Listing toMexico =
        listing("Zildjian 20\" A Custom Ride", "200.00", "USD", "25.00")
            .shippedTo(new Destination("MX", null));
    QuoteView quote = quote(toMexico, correction(null, null, EXAMPLE_BOX, "US"));

    assertThat(quote.shipping()).isNull();
    assertThat(quote.withoutShipping()).isTrue();
    assertThat(quote.shippingForLaredo()).isFalse();
    assertThat(quote.shippingFor()).isEqualTo("MX");
    assertThat(quote.total().amount()).isEqualByComparingTo("275.38");
  }

  @Test
  void withoutADiameterThereIsNoTotalAndTheOwnerIsAsked() {
    QuoteView quote = quote(listing("Zildjian K Custom Dark Ride", "200.00", "USD", "25.00"), null);
    assertThat(quote.status()).isEqualTo(Status.NEEDS_DIAMETER);
    assertThat(quote.total()).isNull();
    assertThat(quote.type()).isEqualTo("RIDE");
  }

  @Test
  void theSizeOfTheSearchStandsInForATitleWithoutOne() {
    OfferRow row =
        row(
            listing("Zildjian K Custom Dark", "200.00", "USD", "25.00"),
            null,
            new SearchWords("Zildjian", "K Custom Dark Crash", "18", null));
    QuoteView quote = costs.quote(row, new DeliveredCosts.Memo());

    assertThat(quote.status()).isEqualTo(Status.QUOTED);
    assertThat(quote.diameterInches()).isEqualByComparingTo("18");
    assertThat(quote.diameterFrom()).isEqualTo("SEARCH");
    assertThat(quote.type()).isEqualTo("CRASH");
    assertThat(estimated.getLast().manufacturer()).isEqualTo("Zildjian");
  }

  @Test
  void theOwnersCorrectionsReplaceWhatWasReadAndEstimated() {
    QuoteView quote =
        quote(
            listing("Zildjian 20\" A Custom Ride", "200.00", "USD", "25.00"),
            correction(new BigDecimal("22"), 9000, null, "CA"));

    assertThat(quote.diameterInches()).isEqualByComparingTo("22");
    assertThat(quote.diameterFrom()).isEqualTo("OWNER");
    assertThat(quote.grams()).isEqualTo(9000);
    assertThat(quote.gramsFrom()).isEqualTo("OWNER");
    assertThat(quote.chargeableKilos()).isEqualByComparingTo("9");
    assertThat(quote.fee().amount()).isEqualByComparingTo("22");
    assertThat(quote.madeIn()).isEqualTo("CA");
    assertThat(quote.correction().grams()).isEqualTo(9000);
    assertThat(estimated).isEmpty();
  }

  @Test
  void hiHatsCountAsAPair() {
    QuoteView quote =
        quote(listing("Zildjian 14\" New Beat Hi Hats", "200.00", "USD", "25.00"), null);
    assertThat(quote.pair()).isTrue();
    assertThat(quote.grams()).isEqualTo(5000);
  }

  @Test
  void anAuctionIsQuotedWithTheCurrentBid() {
    Listing auction =
        new Listing(
                "a",
                null,
                "Sabian 18\" HHX Crash",
                null,
                ItemCondition.USED,
                null,
                new BigDecimal("120.00"),
                "USD",
                new BigDecimal("20.00"),
                "USD",
                Set.of(BuyingFormat.AUCTION),
                "US",
                null,
                null,
                Availability.AVAILABLE)
            .shippedTo(EstafetaRates.WAREHOUSE);
    assertThat(quote(auction, null).auction()).isTrue();
  }

  @Test
  void aFindOutsideTheUnitedStatesIsMarked() {
    Listing fromCanada =
        new Listing(
                "c",
                null,
                "Sabian 18\" HHX Crash",
                null,
                ItemCondition.USED,
                null,
                new BigDecimal("120.00"),
                "USD",
                new BigDecimal("20.00"),
                "USD",
                Set.of(BuyingFormat.FIXED_PRICE),
                "CA",
                null,
                null,
                Availability.AVAILABLE)
            .shippedTo(EstafetaRates.WAREHOUSE);
    QuoteView quote = quote(fromCanada, null);
    assertThat(quote.outsideUs()).isTrue();
    assertThat(quote.itemCountry()).isEqualTo("CA");
  }

  @Test
  void aPriceInAnotherCurrencyIsConvertedWithTheRateOfTheDayOrNotQuoted() {
    QuoteView euros =
        quote(
            listing("Paiste 20\" 2002 Ride", "100.00", "EUR", "10.00"),
            correction(null, null, EXAMPLE_BOX, "US"));
    assertThat(euros.price().amount()).isEqualByComparingTo("110.00");
    assertThat(euros.shipping().amount()).isEqualByComparingTo("11.00");
    assertThat(euros.original().currency()).isEqualTo("EUR");
    assertThat(euros.originalRateDate()).isEqualTo(TODAY);
    assertThat(euros.shippingOriginal().amount()).isEqualByComparingTo("10.00");
    assertThat(euros.rates().warehouse()).isEqualTo("US 78041");
    assertThat(euros.rates().northAmerica()).containsExactly("US", "CA");
    assertThat(euros.rates().otherImportTaxPercent()).isEqualByComparingTo("33.5");

    QuoteView pounds = quote(listing("Paiste 20\" 2002 Ride", "100.00", "GBP", "10.00"), null);
    assertThat(pounds.status()).isEqualTo(Status.NO_RATE);
    assertThat(pounds.total()).isNull();
  }

  @Test
  void aboveAThousandDollarsEstafetaIsAsked() {
    QuoteView quote =
        quote(listing("Zildjian 22\" K Constantinople Ride", "1200.00", "USD", "30.00"), null);
    assertThat(quote.status()).isEqualTo(Status.ASK_ESTAFETA);
    assertThat(quote.total()).isNull();
  }

  @Test
  void aCymbalDescribedByHandIsQuotedLikeAFind() {
    QuoteView quote =
        costs.quote(
            new DeliveredCosts.Described(
                new BigDecimal("200"),
                "usd",
                new BigDecimal("25"),
                false,
                null,
                "Zildjian",
                "A Custom",
                "RIDE",
                new BigDecimal("20"),
                2500,
                EXAMPLE_BOX,
                "US"));
    assertThat(quote.status()).isEqualTo(Status.QUOTED);
    assertThat(quote.total().amount()).isEqualByComparingTo("302.44");
    assertThat(quote.type()).isEqualTo("RIDE");
    assertThat(quote.shippingForLaredo()).isTrue();
    assertThat(quote.itemCountry()).isEqualTo("US");

    QuoteView unknown =
        costs.quote(
            new DeliveredCosts.Described(
                new BigDecimal("200"),
                null,
                null,
                true,
                "DE",
                null,
                null,
                "CRASH",
                new BigDecimal("18"),
                null,
                null,
                null));
    assertThat(unknown.withoutShipping()).isTrue();
    assertThat(unknown.auction()).isTrue();
    assertThat(unknown.outsideUs()).isTrue();
    assertThat(unknown.importTaxPercent()).isEqualByComparingTo("33.5");
  }

  @Test
  void aCymbalFoundByASearchForPercussionOrOtherEquipmentIsQuotedToo() {
    assertThat(DeliveredCosts.cymbal(EquipmentCategory.PERCUSSION, "Zildjian 20\" Ride Cymbal"))
        .isTrue();
    assertThat(DeliveredCosts.cymbal(EquipmentCategory.OTHER, "Sabian 14\" HHX hi-hats")).isTrue();
    assertThat(DeliveredCosts.cymbal(EquipmentCategory.PERCUSSION, "Tama snare drum")).isFalse();
    assertThat(DeliveredCosts.cymbal(EquipmentCategory.DRUMS, "Drum kit with cymbals")).isFalse();
  }

  @Test
  void otherInstrumentsGetNoQuote() {
    Listing guitar = listing("Fender Stratocaster 2019", "900.00", "USD", "50.00");
    DiscoveredOffer offer =
        DiscoveredOffer.found(
            "ebay", "EBAY_US", EquipmentCategory.ELECTRIC_GUITARS, guitar, null, Instant.now());
    assertThat(
            costs.quote(
                new OfferRow(offer, ReviewState.NEW, null, null, 0, null, null, null, null),
                new DeliveredCosts.Memo()))
        .isNull();
  }

  private QuoteView quote(Listing listing, QuoteCorrection correction) {
    return costs.quote(row(listing, correction, null), new DeliveredCosts.Memo());
  }

  private static OfferRow row(Listing listing, QuoteCorrection correction, SearchWords search) {
    DiscoveredOffer offer =
        DiscoveredOffer.found(
            "ebay", "EBAY_US", EquipmentCategory.CYMBALS, listing, null, Instant.now());
    return new OfferRow(offer, ReviewState.NEW, null, null, 0, search, correction, null, null);
  }

  private static QuoteCorrection correction(
      BigDecimal diameter, Integer grams, Box box, String madeIn) {
    return new QuoteCorrection(UUID.randomUUID(), diameter, grams, box, madeIn, Instant.now());
  }

  private static Listing listing(String title, String price, String currency, String shipping) {
    return new Listing(
            "x",
            null,
            title,
            null,
            ItemCondition.USED,
            null,
            new BigDecimal(price),
            currency,
            new BigDecimal(shipping),
            currency,
            Set.of(BuyingFormat.FIXED_PRICE),
            "US",
            null,
            null,
            Availability.AVAILABLE)
        .shippedTo(EstafetaRates.WAREHOUSE);
  }
}
