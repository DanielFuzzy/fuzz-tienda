package com.cymbalvault.currency.domain;

public interface CurrencySettingRepository {

  CurrencySetting load();

  void save(CurrencySetting setting);
}
