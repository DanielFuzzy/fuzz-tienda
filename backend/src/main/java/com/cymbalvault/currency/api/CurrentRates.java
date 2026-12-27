package com.cymbalvault.currency.api;

import com.cymbalvault.shared.domain.Money;
import java.time.LocalDate;
import java.util.Optional;

/** Amounts of today in another currency, only for orientation. */
public interface CurrentRates {

  /**
   * @param rateDate the day of the rate that was used
   */
  record Converted(Money amount, LocalDate rateDate) {}

  /** Empty while no current rate is known. Never takes long and never fails. */
  Optional<Converted> convert(Money amount, String currency);
}
