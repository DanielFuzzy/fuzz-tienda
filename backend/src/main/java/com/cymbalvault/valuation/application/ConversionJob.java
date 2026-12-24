package com.cymbalvault.valuation.application;

import com.cymbalvault.currency.api.ExchangeRates;
import com.cymbalvault.currency.api.ReportingCurrency;
import com.cymbalvault.shared.application.OutboxHandler;
import com.cymbalvault.shared.domain.Money;
import com.cymbalvault.valuation.domain.Conversion;
import com.cymbalvault.valuation.domain.Valuation;
import com.cymbalvault.valuation.domain.ValuationRepository;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** Converts an estimate into the reporting currency, at the rate of the day it was made. */
@Component("valuationConversionJob")
class ConversionJob implements OutboxHandler {

  static final String TOPIC = "valuation.convert-estimate";

  private final ValuationRepository valuations;
  private final ReportingCurrency reporting;
  private final ExchangeRates rates;

  ConversionJob(ValuationRepository valuations, ReportingCurrency reporting, ExchangeRates rates) {
    this.valuations = valuations;
    this.reporting = reporting;
    this.rates = rates;
  }

  @Override
  public String topic() {
    return TOPIC;
  }

  @Override
  public void handle(UUID valuationId) {
    pending(valuationId).ifPresent(work -> valuations.saveConversion(valuationId, convert(work)));
  }

  @Override
  public void giveUp(UUID valuationId) {
    pending(valuationId)
        .ifPresent(work ->
            valuations.saveConversion(
                valuationId,
                Conversion.failed(
                    work.target(), "The exchange rate service could not be reached")));
  }

  private record Work(Valuation valuation, String target) {}

  /** Estimates never change, so a conversion that succeeded is final. */
  private Optional<Work> pending(UUID valuationId) {
    String target = reporting.current().orElse(null);
    if (target == null) {
      return Optional.empty();
    }
    Conversion existing = valuations.conversionsInto(target).get(valuationId);
    if (existing != null && existing.succeeded()) {
      return Optional.empty();
    }
    return valuations
        .findById(valuationId)
        .filter(each -> !each.details().amount().currency().equals(target))
        .map(each -> new Work(each, target));
  }

  private Conversion convert(Work work) {
    Money amount = work.valuation().details().amount();
    return rates
        .find(amount.currency(), work.target(), work.valuation().details().valuedOn())
        .map(rate ->
            new Conversion(
                work.target(),
                amount.convert(rate.rate(), work.target()),
                rate.rate(),
                rate.rateDate(),
                rate.source(),
                null))
        .orElseGet(() ->
            Conversion.failed(
                work.target(),
                "No rate from "
                    + amount.currency()
                    + " to "
                    + work.target()
                    + " is published for that day"));
  }
}
