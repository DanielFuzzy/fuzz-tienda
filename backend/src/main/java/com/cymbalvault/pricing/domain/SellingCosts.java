package com.cymbalvault.pricing.domain;

import java.math.BigDecimal;
import java.util.Objects;
import java.util.stream.Stream;

/** Null means unknown, which is not the same as zero. */
public record SellingCosts(BigDecimal fees, BigDecimal shipping, BigDecimal other) {

  public boolean complete() {
    return fees != null && shipping != null && other != null;
  }

  /** What is known of them, or null when nothing is. */
  BigDecimal known() {
    return Stream.of(fees, shipping, other)
        .filter(Objects::nonNull)
        .reduce(BigDecimal::add)
        .orElse(null);
  }
}
