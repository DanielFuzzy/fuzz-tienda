package com.cymbalvault.marketwatch.domain;

import java.util.Locale;
import java.util.Objects;

/**
 * A place that a provider was asked the cost of shipping to.
 *
 * @param country ISO 3166 code
 * @param postalCode null when only the country was given
 */
public record Destination(String country, String postalCode) {

  public Destination {
    if (country == null || !country.matches("[A-Za-z]{2}")) {
      throw new IllegalArgumentException("A destination needs a two-letter country");
    }
    country = country.toUpperCase(Locale.ROOT);
    postalCode =
        postalCode == null || postalCode.isBlank()
            ? null
            : postalCode.replace(" ", "").toUpperCase(Locale.ROOT);
  }

  /** Null when there is no country. */
  public static Destination of(String country, String postalCode) {
    return country == null || country.isBlank() ? null : new Destination(country, postalCode);
  }

  /** The same country and the same postal code. */
  public boolean is(Destination other) {
    return other != null
        && country.equals(other.country)
        && Objects.equals(postalCode, other.postalCode);
  }
}
