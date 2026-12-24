package com.cymbalvault.currency.application;

import com.cymbalvault.currency.api.ExchangeRates.Rate;
import java.time.LocalDate;
import java.util.Optional;

/** Port to a service that publishes rates. Same contract as {@code ExchangeRates}. */
public interface RateProvider {

  Optional<Rate> fetch(String from, String to, LocalDate day);
}
