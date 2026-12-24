package com.cymbalvault.currency.application;

import com.cymbalvault.currency.api.ReportingCurrency;
import com.cymbalvault.currency.domain.CurrencySetting;
import com.cymbalvault.currency.domain.CurrencySettingRepository;
import com.cymbalvault.shared.application.DomainEventPublisher;
import java.time.Clock;
import java.util.Currency;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class CurrencyService implements ReportingCurrency {

  private final CurrencySettingRepository settings;
  private final DomainEventPublisher events;
  private final Clock clock;

  CurrencyService(CurrencySettingRepository settings, DomainEventPublisher events, Clock clock) {
    this.settings = settings;
    this.events = events;
    this.clock = clock;
  }

  @Override
  @Transactional(readOnly = true)
  public Optional<String> current() {
    return settings.load().reporting();
  }

  public void chooseReportingCurrency(String currency) {
    CurrencySetting setting = settings.load();
    setting.choose(currency, clock.instant());
    settings.save(setting);
    events.publishEventsOf(setting);
  }

  /**
   * Every ISO 4217 code that stands for money. Past currencies count, as old receipts have them.
   */
  public List<String> known() {
    return Currency.getAvailableCurrencies().stream()
        .filter(currency -> currency.getDefaultFractionDigits() >= 0)
        .map(Currency::getCurrencyCode)
        .sorted()
        .toList();
  }
}
