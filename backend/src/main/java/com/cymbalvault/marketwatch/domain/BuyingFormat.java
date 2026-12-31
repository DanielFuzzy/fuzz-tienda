package com.cymbalvault.marketwatch.domain;

import java.util.EnumSet;
import java.util.Set;
import java.util.stream.Collectors;

public enum BuyingFormat {
  FIXED_PRICE,
  AUCTION,
  BEST_OFFER;

  /** Stored as names separated by commas. */
  public static String write(Set<BuyingFormat> formats) {
    return formats.stream().map(Enum::name).sorted().collect(Collectors.joining(","));
  }

  public static Set<BuyingFormat> read(String text) {
    Set<BuyingFormat> formats = EnumSet.noneOf(BuyingFormat.class);
    if (text != null) {
      for (String name : text.split(",")) {
        if (!name.isBlank()) {
          formats.add(valueOf(name.strip()));
        }
      }
    }
    return formats;
  }
}
