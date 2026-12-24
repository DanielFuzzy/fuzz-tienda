package com.cymbalvault.currency.domain;

import com.cymbalvault.currency.api.ReportingCurrencyChanged;
import com.cymbalvault.shared.domain.AggregateRoot;
import com.cymbalvault.shared.domain.Money;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/** The owner's choice of reporting currency. */
public final class CurrencySetting extends AggregateRoot {

  private String reporting;

  public CurrencySetting(String reporting) {
    this.reporting = reporting;
  }

  public Optional<String> reporting() {
    return Optional.ofNullable(reporting);
  }

  public void choose(String currency, Instant now) {
    String code = Money.currency(currency).getCurrencyCode();
    if (!code.equals(reporting)) {
      reporting = code;
      raise(new ReportingCurrencyChanged(UUID.randomUUID(), now, code));
    }
  }
}
