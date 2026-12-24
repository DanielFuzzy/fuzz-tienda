package com.cymbalvault.acquisition.infrastructure;

import com.cymbalvault.acquisition.application.AcquisitionService;
import com.cymbalvault.currency.api.ReportingCurrencyChanged;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/** Schedules the new conversions in the transaction that changes the currency. */
@Component
class ReportingCurrencyListener {

  private final AcquisitionService acquisitions;

  ReportingCurrencyListener(AcquisitionService acquisitions) {
    this.acquisitions = acquisitions;
  }

  @EventListener
  void on(ReportingCurrencyChanged event) {
    acquisitions.convertAll();
  }
}
