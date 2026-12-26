package com.cymbalvault.aiingestion.domain;

import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Finds the number of an order in an email, only to notice when a second email is about the same
 * one. Rather none than a wrong one.
 */
public final class OrderNumber {

  private static final Pattern EBAY = Pattern.compile("(?<![\\d-])\\d{2}-\\d{5}-\\d{5}(?![\\d-])");

  /** English and Spanish. The number follows on the same line or the next one. */
  private static final Pattern LABELLED =
      Pattern.compile(
          "\\b(?:order|pedido|orden)\\s*(?:number|no\\.?|nr\\.?|id|n[úu]mero|n\\.?[ºo°])?"
              + "\\s*[:#]?\\s*[#]?\\s*([A-Z0-9][A-Z0-9-]{4,39})(?![\\w-])",
          Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

  private static final Pattern NUMBER_FIRST =
      Pattern.compile(
          "(?:n[úu]mero|n\\.?[ºo°])\\s+de\\s+(?:pedido|orden)\\s*[:#]?\\s*[#]?\\s*"
              + "([A-Z0-9][A-Z0-9-]{4,39})(?![\\w-])",
          Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

  private OrderNumber() {}

  public static Optional<String> findIn(String text) {
    Matcher ebay = EBAY.matcher(text);
    if (ebay.find()) {
      return Optional.of(ebay.group());
    }
    for (Pattern pattern : new Pattern[] {NUMBER_FIRST, LABELLED}) {
      Matcher matcher = pattern.matcher(text);
      while (matcher.find()) {
        String number = matcher.group(1).toUpperCase(Locale.ROOT);
        // Words follow "order" far more often than numbers do, and so do dates.
        if (number.chars().filter(Character::isDigit).count() >= 4
            && !number.matches("\\d{1,4}-\\d{1,2}-\\d{1,4}")) {
          return Optional.of(number);
        }
      }
    }
    return Optional.empty();
  }
}
