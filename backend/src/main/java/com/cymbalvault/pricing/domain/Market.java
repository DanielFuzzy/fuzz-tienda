package com.cymbalvault.pricing.domain;

/** Where cymbals are sold. Prices of one market say nothing about another, whatever the rate. */
public enum Market {
  MEXICO("MXN"),
  UNITED_STATES("USD");

  private final String currency;

  Market(String currency) {
    this.currency = currency;
  }

  public String currency() {
    return currency;
  }
}
