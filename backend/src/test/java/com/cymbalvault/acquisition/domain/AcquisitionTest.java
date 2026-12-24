package com.cymbalvault.acquisition.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cymbalvault.acquisition.api.AcquisitionCorrected;
import com.cymbalvault.acquisition.api.AcquisitionRecorded;
import com.cymbalvault.shared.domain.ConflictException;
import com.cymbalvault.shared.domain.Money;
import com.cymbalvault.shared.domain.RuleViolationException;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class AcquisitionTest {

  private static final Instant NOW = Instant.parse("2026-12-24T10:00:00Z");
  private static final LocalDate DAY = LocalDate.of(2024, 5, 17);

  @Test
  void totalAddsWhatIsKnownButNeedsAPrice() {
    assertThat(cost("100", "12.50", null).total()).contains(money("112.50"));
    assertThat(cost("0", null, null).total()).as("a gift is free").contains(money("0"));
    assertThat(cost(null, "12.50", null).total()).as("unknown is not zero").isEmpty();
    assertThat(new Cost("EUR", null, null, null)).isEqualTo(Cost.UNKNOWN);
    assertThatThrownBy(() -> new Cost(null, BigDecimal.ONE, null, null))
        .hasMessage("Choose the currency of the amounts");
  }

  @Test
  void conversionCountsOnlyWhileItMatchesTheRecord() {
    Acquisition acquisition =
        Acquisition.record(UUID.randomUUID(), details(cost("100", null, null), DAY), NOW);
    Conversion conversion =
        Conversion.of(money("100"), DAY, "USD", new BigDecimal("1.1"), DAY, "Test");
    assertThat(acquisition.matches(conversion)).isTrue();
    assertThat(conversion.result()).isEqualTo(new Money(new BigDecimal("110"), "USD"));

    acquisition.correct(details(cost("100", null, null), DAY.minusDays(1)), 0, NOW);
    assertThat(acquisition.matches(conversion)).as("another day, another rate").isFalse();
    acquisition.correct(details(cost("90", "5", null), DAY), 0, NOW);
    assertThat(acquisition.matches(conversion)).isFalse();
    acquisition.correct(details(cost("90", "10", null), DAY), 0, NOW);
    assertThat(acquisition.matches(conversion)).as("same total and day").isTrue();
    assertThat(acquisition.pullEvents())
        .hasAtLeastOneElementOfType(AcquisitionRecorded.class)
        .hasAtLeastOneElementOfType(AcquisitionCorrected.class);
  }

  @Test
  void correctionNeedsTheCurrentVersion() {
    Acquisition acquisition =
        Acquisition.record(UUID.randomUUID(), details(Cost.UNKNOWN, null), NOW);
    assertThatThrownBy(() -> acquisition.correct(details(Cost.UNKNOWN, DAY), 3, NOW))
        .isInstanceOf(ConflictException.class);
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "javascript:alert(1)",
        "ftp://a.example/x",
        "https:///x",
        "a.example",
        "https://a b"
      })
  void listingAddressMustBeAWebPage(String url) {
    assertThatThrownBy(() ->
            new AcquisitionDetails(
                AcquisitionSource.EBAY, null, null, Cost.UNKNOWN, null, url, null, null))
        .isInstanceOf(RuleViolationException.class);
  }

  @Test
  void otherSourcesNeedAName() {
    assertThatThrownBy(() ->
            new AcquisitionDetails(
                AcquisitionSource.OTHER, " ", null, Cost.UNKNOWN, null, null, null, null))
        .hasMessage("Source is required");
  }

  private static AcquisitionDetails details(Cost cost, LocalDate day) {
    return new AcquisitionDetails(
        AcquisitionSource.LOCAL_SHOP, null, day, cost, null, null, null, null);
  }

  private static Cost cost(String price, String shipping, String fees) {
    return new Cost("EUR", decimal(price), decimal(shipping), decimal(fees));
  }

  private static BigDecimal decimal(String value) {
    return value == null ? null : new BigDecimal(value);
  }

  private static Money money(String amount) {
    return new Money(new BigDecimal(amount), "EUR");
  }
}
