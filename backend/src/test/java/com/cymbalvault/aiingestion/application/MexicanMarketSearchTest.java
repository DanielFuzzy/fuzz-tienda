package com.cymbalvault.aiingestion.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.cymbalvault.aiingestion.api.MarketSearch.Model;
import com.cymbalvault.aiingestion.api.MarketSearch.Offer;
import com.cymbalvault.aiingestion.application.CymbalAnalyst.AnalysisImpossibleException;
import com.cymbalvault.aiingestion.application.CymbalAnalyst.FoundPrice;
import com.cymbalvault.aiingestion.application.CymbalAnalyst.PriceFindings;
import com.cymbalvault.aiingestion.application.CymbalAnalyst.StatedCondition;
import java.math.BigDecimal;
import java.time.Clock;
import java.util.List;
import org.junit.jupiter.api.Test;

class MexicanMarketSearchTest {

  private static final Model RIDE =
      new Model("Meinl", "HCS", "Ride", "RIDE", BigDecimal.valueOf(20));

  private final CymbalAnalyst analyst = mock();
  private final MexicanMarketSearch search = new MexicanMarketSearch(analyst, Clock.systemUTC());

  private static FoundPrice price(int price, boolean used, String currency) {
    return new FoundPrice(
        "Ride", "https://shop.mx/a", price, currency, used, StatedCondition.UNKNOWN, true, "", "");
  }

  private static PriceFindings found(FoundPrice... prices) {
    return new PriceFindings(List.of(prices));
  }

  @Test
  void enoughUsedOnesNeedNoOtherSearch() {
    when(analyst.searchPrices(anyString()))
        .thenReturn(found(price(1, true, "MXN"), price(2, true, "MXN"), price(3, true, "MXN")));
    assertThat(search.inMexico(RIDE).orElseThrow()).hasSize(3);
    verify(analyst, never()).searchNewPrices(anyString());
  }

  @Test
  void withTooFewTheNewPriceIsLookedForToo() {
    when(analyst.searchPrices(anyString()))
        .thenReturn(found(price(1, true, "MXN"), price(2, true, "USD"), price(3, true, "USD")));
    when(analyst.searchNewPrices(anyString())).thenReturn(found(price(4, false, "MXN")));
    assertThat(search.inMexico(RIDE).orElseThrow())
        .extracting(Offer::used)
        .containsExactly(true, false);
  }

  @Test
  void eitherSearchCanFailAlone() {
    when(analyst.searchPrices(anyString())).thenThrow(new AnalysisImpossibleException("No"));
    when(analyst.searchNewPrices(anyString())).thenReturn(found(price(4, false, "MXN")));
    assertThat(search.inMexico(RIDE).orElseThrow()).hasSize(1);

    CymbalAnalyst other = mock();
    when(other.searchPrices(anyString())).thenReturn(found(price(1, true, "MXN")));
    when(other.searchNewPrices(anyString())).thenThrow(new IllegalStateException("Too busy"));
    assertThat(new MexicanMarketSearch(other, Clock.systemUTC()).inMexico(RIDE).orElseThrow())
        .hasSize(1);
  }

  @Test
  void withNothingFoundAFailureIsTriedAgainOrAdmitted() {
    when(analyst.searchPrices(anyString())).thenReturn(found());
    when(analyst.searchNewPrices(anyString())).thenThrow(new IllegalStateException("Too busy"));
    assertThatThrownBy(() -> search.inMexico(RIDE)).isInstanceOf(IllegalStateException.class);

    CymbalAnalyst other = mock();
    when(other.searchPrices(anyString())).thenThrow(new AnalysisImpossibleException("No"));
    when(other.searchNewPrices(anyString())).thenThrow(new AnalysisImpossibleException("No"));
    assertThat(new MexicanMarketSearch(other, Clock.systemUTC()).inMexico(RIDE)).isEmpty();
  }
}
