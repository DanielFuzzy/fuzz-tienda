package com.cymbalvault.marketwatch.domain;

import java.util.Map;

/**
 * What a seller says about an item beyond its title. Text of strangers. It is read once and not
 * stored.
 *
 * @param aspects such as Brand or Size, by their names in lower case
 * @param conditionNote what the seller writes about its condition, or null
 */
public record ItemDetails(Map<String, String> aspects, String conditionNote) {

  public static final ItemDetails NONE = new ItemDetails(Map.of(), null);

  public ItemDetails {
    aspects = Map.copyOf(aspects);
  }

  /** The first of these that the seller has filled in, or null. */
  String first(String... names) {
    for (String name : names) {
      String value = aspects.get(name);
      if (value != null && !value.isBlank()) {
        return value.strip();
      }
    }
    return null;
  }
}
