package com.cymbalvault.valuation.domain;

import com.cymbalvault.shared.domain.Money;
import java.math.BigDecimal;
import java.time.LocalDate;

/** An estimate in another currency. Without a result, the problem says why. */
public record Conversion(
    String targetCurrency,
    Money result,
    BigDecimal rate,
    LocalDate rateDate,
    String rateSource,
    String problem) {

  public static Conversion failed(String target, String problem) {
    return new Conversion(target, null, null, null, null, problem);
  }

  public boolean succeeded() {
    return result != null;
  }
}
