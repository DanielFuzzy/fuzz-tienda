package com.cymbalvault.currency.application;

import com.cymbalvault.currency.api.ExchangeRates.Rate;
import java.time.LocalDate;
import java.util.Optional;

/** Port to the rates that were fetched before. */
public interface RateArchive {

  Optional<Rate> find(String from, String to, LocalDate day);

  void keep(String from, String to, LocalDate day, Rate rate);
}
