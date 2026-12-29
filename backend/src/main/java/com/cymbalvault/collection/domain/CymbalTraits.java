package com.cymbalvault.collection.domain;

import java.math.BigDecimal;

/** What an estimate needs to know about a cymbal, which may not be registered yet. */
public record CymbalTraits(
    String manufacturer,
    String productLine,
    String name,
    CymbalType type,
    BigDecimal diameterInches,
    String alloy) {

  boolean sameLineAs(CymbalTraits other) {
    return type == other.type
        && manufacturer.equalsIgnoreCase(other.manufacturer)
        && productLine.equalsIgnoreCase(other.productLine);
  }

  boolean sameModelAs(CymbalTraits other) {
    return sameLineAs(other)
        && name.equalsIgnoreCase(other.name)
        && diameterInches.compareTo(other.diameterInches) == 0;
  }
}
