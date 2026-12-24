package com.cymbalvault.acquisition.application;

import com.cymbalvault.acquisition.domain.Acquisition;
import com.cymbalvault.acquisition.domain.AcquisitionRepository;
import com.cymbalvault.acquisition.domain.Conversion;
import com.cymbalvault.currency.api.ExchangeRates;
import com.cymbalvault.currency.api.ReportingCurrency;
import com.cymbalvault.shared.application.OutboxHandler;
import com.cymbalvault.shared.domain.Money;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** Converts the total of an acquisition into the reporting currency, at the rate of its day. */
@Component
class ConversionJob implements OutboxHandler {

  static final String TOPIC = "acquisition.convert-total";

  private final AcquisitionRepository acquisitions;
  private final ReportingCurrency reporting;
  private final ExchangeRates rates;

  ConversionJob(
      AcquisitionRepository acquisitions, ReportingCurrency reporting, ExchangeRates rates) {
    this.acquisitions = acquisitions;
    this.reporting = reporting;
    this.rates = rates;
  }

  @Override
  public String topic() {
    return TOPIC;
  }

  @Override
  public void handle(UUID acquisitionId) {
    pending(acquisitionId)
        .ifPresent(work -> acquisitions.saveConversion(acquisitionId, convert(work)));
  }

  @Override
  public void giveUp(UUID acquisitionId) {
    pending(acquisitionId)
        .ifPresent(work ->
            acquisitions.saveConversion(
                acquisitionId, work.failed("The exchange rate service could not be reached")));
  }

  private record Work(Money total, LocalDate day, String target) {
    Conversion failed(String problem) {
      return Conversion.failed(total, day, target, problem);
    }
  }

  /** What is left to do. A conversion that still matches is kept, above all one made by hand. */
  private Optional<Work> pending(UUID acquisitionId) {
    String target = reporting.current().orElse(null);
    Acquisition acquisition = acquisitions.findById(acquisitionId).orElse(null);
    if (target == null || acquisition == null) {
      return Optional.empty();
    }
    Conversion existing = acquisitions.conversionsInto(target).get(acquisitionId);
    if (existing != null && existing.succeeded() && acquisition.matches(existing)) {
      return Optional.empty();
    }
    return acquisition
        .details()
        .cost()
        .total()
        .filter(total -> !total.currency().equals(target))
        .map(total -> new Work(total, acquisition.details().acquiredOn(), target));
  }

  private Conversion convert(Work work) {
    if (work.day() == null) {
      return work.failed("The date of the purchase is unknown, so there is no rate to look up");
    }
    String from = work.total().currency();
    return rates
        .find(from, work.target(), work.day())
        .map(rate ->
            Conversion.of(
                work.total(),
                work.day(),
                work.target(),
                rate.rate(),
                rate.rateDate(),
                rate.source()))
        .orElseGet(() ->
            work.failed(
                "No rate from " + from + " to " + work.target() + " is published for that day"));
  }
}
