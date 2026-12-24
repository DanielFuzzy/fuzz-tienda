package com.cymbalvault.currency.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Optional;

/** Published historical exchange rates. */
public interface ExchangeRates {

  /** One unit of the source currency is worth this many units of the target currency. */
  record Rate(BigDecimal rate, LocalDate rateDate, String source) {}

  /**
   * Finds the rate for a day, or the last one published before it. Empty means that nobody
   * publishes such a rate. An exception means that the service can't be reached right now.
   */
  Optional<Rate> find(String from, String to, LocalDate day);
}
