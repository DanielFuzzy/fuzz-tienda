package com.cymbalvault.valuation.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cymbalvault.shared.domain.Money;
import com.cymbalvault.valuation.api.ValuationRecorded;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ValuationTest {

  private static final LocalDate DAY = LocalDate.parse("2026-12-24");
  private static final Money PRICE = new Money(BigDecimal.TEN, "EUR");
  private static final MarketListing LISTING =
      new MarketListing("Crash", null, MarketListing.Kind.SOLD, PRICE, DAY);

  @Test
  void comparisonNeedsSomethingToCompareWith() {
    assertThatThrownBy(() -> details(ValuationMethod.COMPARABLE_LISTINGS, List.of()))
        .hasMessage("Add at least one listing that the estimate is based on");
    assertThat(details(ValuationMethod.OWN_JUDGEMENT, List.of()).listings()).isEmpty();
    assertThatThrownBy(() -> details(ValuationMethod.PRICE_GUIDE, Collections.nCopies(21, LISTING)))
        .hasMessage("A valuation has at most 20 listings");
  }

  @Test
  void listingAddressMustBeAWebPage() {
    assertThatThrownBy(() ->
            new MarketListing("Crash", "javascript:alert(1)", MarketListing.Kind.ASKED, PRICE, DAY))
        .hasMessage("The listing address must start with https:// or http://");
  }

  @Test
  void recordingIsAnnounced() {
    UUID cymbal = UUID.randomUUID();
    Valuation valuation =
        Valuation.record(
            cymbal,
            details(ValuationMethod.APPRAISAL, List.of()),
            Instant.parse("2026-12-24T10:00:00Z"));
    assertThat(valuation.pullEvents())
        .singleElement()
        .isInstanceOfSatisfying(
            ValuationRecorded.class,
            event -> {
              assertThat(event.cymbalId()).isEqualTo(cymbal);
              assertThat(event.valuationId()).isEqualTo(valuation.id());
            });
  }

  private static Valuation.Details details(ValuationMethod method, List<MarketListing> listings) {
    return new Valuation.Details(PRICE, DAY, method, Confidence.LOW, listings, " ");
  }
}
