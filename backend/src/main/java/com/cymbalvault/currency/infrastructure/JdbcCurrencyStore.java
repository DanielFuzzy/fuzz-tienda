package com.cymbalvault.currency.infrastructure;

import com.cymbalvault.currency.api.ExchangeRates.Rate;
import com.cymbalvault.currency.application.RateArchive;
import com.cymbalvault.currency.domain.CurrencySetting;
import com.cymbalvault.currency.domain.CurrencySettingRepository;
import java.time.LocalDate;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcCurrencyStore implements CurrencySettingRepository, RateArchive {

  private final JdbcClient jdbc;

  JdbcCurrencyStore(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public CurrencySetting load() {
    return new CurrencySetting(
        jdbc.sql("select reporting_currency from currency.setting")
            .query(String.class)
            .optional()
            .orElse(null));
  }

  @Override
  public void save(CurrencySetting setting) {
    jdbc.sql(
            """
            insert into currency.setting (reporting_currency) values (:currency)
            on conflict (only_row) do update set reporting_currency = excluded.reporting_currency
            """)
        .param("currency", setting.reporting().orElseThrow())
        .update();
  }

  @Override
  public Optional<Rate> find(String from, String to, LocalDate day) {
    return jdbc.sql(
            """
            select rate, rate_date, source from currency.rate
            where from_currency = :from and to_currency = :to and asked_for = :day
            """)
        .param("from", from)
        .param("to", to)
        .param("day", day)
        .query(Rate.class)
        .optional();
  }

  @Override
  public void keep(String from, String to, LocalDate day, Rate rate) {
    jdbc.sql(
            """
            insert into currency.rate (from_currency, to_currency, asked_for, rate, rate_date, source)
            values (:from, :to, :day, :rate, :rateDate, :source)
            on conflict do nothing
            """)
        .param("from", from)
        .param("to", to)
        .param("day", day)
        .param("rate", rate.rate())
        .param("rateDate", rate.rateDate())
        .param("source", rate.source())
        .update();
  }
}
