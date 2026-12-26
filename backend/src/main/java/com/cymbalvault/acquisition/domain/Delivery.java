package com.cymbalvault.acquisition.domain;

import com.cymbalvault.shared.domain.RuleViolationException;
import com.cymbalvault.shared.domain.Text;
import java.time.LocalDate;
import java.util.Objects;
import java.util.UUID;

/**
 * The way of one purchase to the owner. Dates are what the seller or carrier announced. That it has
 * arrived is only ever said by the owner.
 *
 * @param arrivedOn null while it is on its way
 */
public record Delivery(UUID acquisitionId, Plan plan, LocalDate arrivedOn) {

  public enum Status {
    ORDERED,
    SHIPPED,
    ARRIVED
  }

  /** Null means "not known". A single day is kept as the last one. */
  public record Plan(
      boolean shipped,
      LocalDate expectedFrom,
      LocalDate expectedBy,
      String carrier,
      String trackingNumber) {

    public Plan {
      carrier = Text.optional(carrier, "Carrier", 100);
      trackingNumber = Text.optional(trackingNumber, "Tracking number", 100);
      // Nobody can track what has not been sent.
      shipped = shipped || trackingNumber != null;
      if (expectedBy == null) {
        expectedBy = expectedFrom;
      }
      if (expectedFrom != null && expectedFrom.isAfter(expectedBy)) {
        throw new RuleViolationException(
            "delivery_dates_reversed", "The first day of the delivery must be before the last");
      }
      if (expectedFrom != null && expectedFrom.equals(expectedBy)) {
        expectedFrom = null;
      }
    }

    /** Newer news replace what they mention. The dates belong together. */
    Plan with(Plan news) {
      boolean newDates = news.expectedBy != null;
      return new Plan(
          shipped || news.shipped,
          newDates ? news.expectedFrom : expectedFrom,
          newDates ? news.expectedBy : expectedBy,
          news.carrier != null ? news.carrier : carrier,
          news.trackingNumber != null ? news.trackingNumber : trackingNumber);
    }
  }

  public Delivery {
    Objects.requireNonNull(acquisitionId);
    Objects.requireNonNull(plan);
  }

  public Status status() {
    if (arrivedOn != null) {
      return Status.ARRIVED;
    }
    return plan.shipped() ? Status.SHIPPED : Status.ORDERED;
  }

  /** Replaces everything that was known. */
  public Delivery planned(Plan newPlan) {
    requireOnItsWay();
    return new Delivery(acquisitionId, newPlan, null);
  }

  public Delivery updated(Plan news) {
    return planned(plan.with(news));
  }

  public Delivery arrived(LocalDate day, LocalDate today) {
    requireOnItsWay();
    if (day.isAfter(today)) {
      throw new RuleViolationException("arrival_in_future", "It can't have arrived in the future");
    }
    return new Delivery(acquisitionId, plan, day);
  }

  /** For an arrival that was recorded by mistake. */
  public Delivery notArrived() {
    return new Delivery(acquisitionId, plan, null);
  }

  private void requireOnItsWay() {
    if (arrivedOn != null) {
      throw new RuleViolationException("already_arrived", "This purchase has already arrived");
    }
  }
}
