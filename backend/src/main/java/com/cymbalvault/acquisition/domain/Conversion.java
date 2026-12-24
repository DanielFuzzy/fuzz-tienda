package com.cymbalvault.acquisition.domain;

import com.cymbalvault.shared.domain.Money;
import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * The total of an acquisition in another currency, with its evidence. When no rate could be found
 * the result is null and the problem says why.
 */
public record Conversion(
    Money source,
    LocalDate acquiredOn,
    String targetCurrency,
    Money result,
    BigDecimal rate,
    LocalDate rateDate,
    String rateSource,
    String problem) {

  public static Conversion of(
      Money source,
      LocalDate acquiredOn,
      String target,
      BigDecimal rate,
      LocalDate rateDate,
      String rateSource) {
    return new Conversion(
        source, acquiredOn, target, source.convert(rate, target), rate, rateDate, rateSource, null);
  }

  public static Conversion failed(
      Money source, LocalDate acquiredOn, String target, String problem) {
    return new Conversion(source, acquiredOn, target, null, null, null, null, problem);
  }

  public boolean succeeded() {
    return result != null;
  }
}
