package com.cymbalvault.marketwatch.infrastructure.ebay;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * The keys of an eBay developer application. Off until both are set. They stay on the server and
 * are never shown, logged or sent anywhere but to eBay.
 *
 * @param environment sandbox or production; they have separate keys
 * @param dailyCalls stays below eBay's default of 5,000 calls a day, so that tests by hand still
 *     fit
 * @param apiUrl only for tests
 * @param authUrl only for tests
 */
@ConfigurationProperties("cymbal-vault.marketwatch.ebay")
record EbayProperties(
    @DefaultValue("sandbox") String environment,
    String clientId,
    String clientSecret,
    @DefaultValue("4000") int dailyCalls,
    @DefaultValue("2") int pagesPerRun,
    @DefaultValue("100") int pageSize,
    String apiUrl,
    String authUrl) {

  boolean production() {
    return "production".equalsIgnoreCase(environment);
  }

  boolean configured() {
    return set(clientId) && set(clientSecret);
  }

  /** A placeholder copied from .env.example counts as missing. */
  static boolean set(String value) {
    return value != null && !value.isBlank() && !value.strip().equalsIgnoreCase("change-me");
  }

  String api() {
    if (apiUrl != null && !apiUrl.isBlank()) {
      return apiUrl;
    }
    return production() ? "https://api.ebay.com" : "https://api.sandbox.ebay.com";
  }

  String auth() {
    return authUrl != null && !authUrl.isBlank() ? authUrl : api();
  }

  /** Never the secret itself. */
  @Override
  public String toString() {
    return "EbayProperties[environment=" + environment + ", configured=" + configured() + "]";
  }
}
