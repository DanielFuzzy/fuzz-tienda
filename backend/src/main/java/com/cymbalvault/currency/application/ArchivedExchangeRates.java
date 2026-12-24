package com.cymbalvault.currency.application;

import com.cymbalvault.currency.api.ExchangeRates;
import java.time.LocalDate;
import java.util.Optional;
import org.springframework.stereotype.Service;

/** Fetches every rate once, so results stay reproducible and the service is spared. */
@Service
class ArchivedExchangeRates implements ExchangeRates {

  private final RateArchive archive;
  private final RateProvider provider;

  ArchivedExchangeRates(RateArchive archive, RateProvider provider) {
    this.archive = archive;
    this.provider = provider;
  }

  @Override
  public Optional<Rate> find(String from, String to, LocalDate day) {
    Optional<Rate> known = archive.find(from, to, day);
    if (known.isPresent()) {
      return known;
    }
    Optional<Rate> fetched = provider.fetch(from, to, day);
    fetched.ifPresent(rate -> archive.keep(from, to, day, rate));
    return fetched;
  }
}
