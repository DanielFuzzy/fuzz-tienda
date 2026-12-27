package com.cymbalvault.showroom.application;

import com.cymbalvault.currency.api.CurrentRates;
import com.cymbalvault.shared.domain.Money;
import com.cymbalvault.showroom.application.ShowroomViews.Converted;
import java.util.List;
import org.springframework.stereotype.Component;

/** Prices in the currencies that visitors can choose. */
@Component
class ShopRates {

  private static final List<String> CURRENCIES = List.of("MXN", "USD");

  private final CurrentRates rates;

  ShopRates(CurrentRates rates) {
    this.rates = rates;
  }

  /** Into every other currency of the shop, as far as a current rate is known. */
  List<Converted> convert(Money price) {
    return CURRENCIES.stream()
        .filter(currency -> !currency.equals(price.currency()))
        .flatMap(currency -> rates.convert(price, currency).stream())
        .map(each ->
            new Converted(each.amount().amount(), each.amount().currency(), each.rateDate()))
        .toList();
  }
}
