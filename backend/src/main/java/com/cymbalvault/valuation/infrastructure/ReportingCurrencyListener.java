package com.cymbalvault.valuation.infrastructure;

import com.cymbalvault.currency.api.ReportingCurrencyChanged;
import com.cymbalvault.valuation.application.ValuationService;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/** Schedules the new conversions in the transaction that changes the currency. */
@Component("valuationReportingCurrencyListener")
class ReportingCurrencyListener {

  private final ValuationService valuations;

  ReportingCurrencyListener(ValuationService valuations) {
    this.valuations = valuations;
  }

  @EventListener
  void on(ReportingCurrencyChanged event) {
    valuations.convertAll();
  }
}
