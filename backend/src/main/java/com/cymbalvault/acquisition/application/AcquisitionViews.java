package com.cymbalvault.acquisition.application;

import com.cymbalvault.acquisition.domain.AcquisitionSource;
import com.cymbalvault.acquisition.domain.Delivery;
import com.cymbalvault.collection.api.CymbalDirectory.CymbalReference;
import com.cymbalvault.shared.domain.Money;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** What the interface shows about acquisitions. */
public final class AcquisitionViews {

  private AcquisitionViews() {}

  public enum ReportingState {
    /** No reporting currency is chosen, or no price is known. */
    NONE,
    /** Paid in the reporting currency, so nothing had to be converted. */
    ORIGINAL,
    CONVERTED,
    WAITING,
    UNAVAILABLE
  }

  /**
   * The total in the reporting currency. Only a conversion has a rate, and only a failure a
   * problem.
   */
  public record ReportingAmount(
      ReportingState state,
      Money amount,
      BigDecimal rate,
      LocalDate rateDate,
      String rateSource,
      String problem) {

    static ReportingAmount without(ReportingState state, String problem) {
      return new ReportingAmount(state, null, null, null, null, problem);
    }
  }

  /** Dates are what was announced, and null when nothing was. */
  public record DeliveryView(
      Delivery.Status status,
      LocalDate expectedFrom,
      LocalDate expectedBy,
      String carrier,
      String trackingNumber,
      LocalDate arrivedOn) {
    static DeliveryView of(Delivery delivery) {
      Delivery.Plan plan = delivery.plan();
      return new DeliveryView(
          delivery.status(),
          plan.expectedFrom(),
          plan.expectedBy(),
          plan.carrier(),
          plan.trackingNumber(),
          delivery.arrivedOn());
    }
  }

  public record OpenDelivery(UUID acquisitionId, CymbalReference cymbal, DeliveryView delivery) {}

  /**
   * @param delivery null when nobody follows it
   */
  public record AcquisitionView(
      UUID id,
      CymbalReference cymbal,
      AcquisitionSource source,
      String sourceName,
      LocalDate acquiredOn,
      String currency,
      BigDecimal price,
      BigDecimal shipping,
      BigDecimal feesAndTaxes,
      Money total,
      ReportingAmount reporting,
      String seller,
      String listingUrl,
      String advertisedCondition,
      String notes,
      DeliveryView delivery,
      long version) {}

  /** The year is null for purchases without a date. */
  public record YearTotal(Integer year, BigDecimal amount) {}

  public record CurrencyTotal(Money total, int acquisitions) {}

  /**
   * Money figures are null without a reporting currency.
   *
   * @param collectionCost paid for the cymbals that are in the collection now
   * @param costKnown how many of those cymbals the figure covers
   * @param spentByYear everything ever paid, cymbals that have left included
   * @param incomplete acquisitions whose price is known but could not be converted yet
   */
  public record AcquisitionSummary(
      String reportingCurrency,
      BigDecimal collectionCost,
      int costKnown,
      int cymbals,
      List<YearTotal> spentByYear,
      List<CurrencyTotal> spentByCurrency,
      int incomplete,
      List<CymbalReference> notRecorded) {}
}
