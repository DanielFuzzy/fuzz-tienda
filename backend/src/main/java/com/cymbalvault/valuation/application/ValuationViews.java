package com.cymbalvault.valuation.application;

import com.cymbalvault.collection.api.CymbalDirectory.CymbalReference;
import com.cymbalvault.shared.domain.Money;
import com.cymbalvault.valuation.domain.Confidence;
import com.cymbalvault.valuation.domain.MarketListing;
import com.cymbalvault.valuation.domain.ValuationMethod;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** What the interface shows about valuations. */
public final class ValuationViews {

  private ValuationViews() {}

  public enum ReportingState {
    /** No reporting currency is chosen. */
    NONE,
    /** Estimated in the reporting currency, so nothing had to be converted. */
    ORIGINAL,
    CONVERTED,
    WAITING,
    UNAVAILABLE
  }

  /** The estimate in the reporting currency. Only a conversion has a rate. */
  public record ReportingAmount(
      ReportingState state,
      Money amount,
      BigDecimal rate,
      LocalDate rateDate,
      String rateSource,
      String problem) {}

  public record ValuationView(
      UUID id,
      Money amount,
      LocalDate valuedOn,
      ValuationMethod method,
      Confidence confidence,
      List<MarketListing> listings,
      String notes,
      ReportingAmount reporting) {}

  /**
   * The latest estimate of a cymbal.
   *
   * @param paid what it cost, or null while that is not completely known
   */
  public record CymbalValue(CymbalReference cymbal, ValuationView latest, Money paid) {}

  /** Covers only cymbals with both figures. Anything else would not be a fair comparison. */
  public record Comparison(int cymbals, BigDecimal paid, BigDecimal estimated) {}

  /**
   * Covers the cymbals that are in the collection now. Money figures are null without a reporting
   * currency.
   *
   * @param estimated how many cymbals the value covers
   * @param incomplete estimated cymbals whose value could not be converted yet
   */
  public record ValuationSummary(
      String reportingCurrency,
      BigDecimal collectionValue,
      int estimated,
      int cymbals,
      int incomplete,
      Comparison comparison,
      List<CymbalValue> values,
      List<CymbalReference> notEstimated) {}
}
