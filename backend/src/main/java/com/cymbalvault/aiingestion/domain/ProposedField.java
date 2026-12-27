package com.cymbalvault.aiingestion.domain;

import com.cymbalvault.shared.domain.DomainException;
import com.cymbalvault.shared.domain.Money;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * What an analysis may suggest. Each field knows which values make sense, so that nonsense never
 * reaches the review. The choices are the names used by the collection and acquisition modules.
 */
public enum ProposedField {
  MANUFACTURER(text(120), "Manufacturer or brand"),
  PRODUCT_LINE(text(120), "Product line, such as 2002 or K Custom"),
  MODEL_NAME(text(120), "Model within the line, such as Medium or Dark Crash, without the size"),
  TYPE(
      choice(
          "CRASH",
          "RIDE",
          "HI_HAT",
          "SPLASH",
          "CHINA",
          "CRASH_RIDE",
          "EFFECTS",
          "BELL",
          "GONG",
          "OTHER"),
      "Kind of cymbal"),
  DIAMETER_INCHES(
      number("4", "80", 2),
      "Diameter in inches, only if written somewhere or shown by a ruler in a photo"),
  ALLOY(text(80), "Alloy, only if written somewhere"),
  FINISH(text(80), "Finish, such as brilliant or traditional"),
  MARKINGS(text(500), "Logos, stamps, ink and other markings that can be read"),
  SERIAL_NUMBER(text(120), "Serial number, exactly as written"),
  WEIGHT_GRAMS(
      number("1", "100000", 0),
      "Weight in whole grams, only if written somewhere or shown by a scale in a photo"),
  PRODUCTION_YEAR(number("1600", "9999", 0), "Production year, only if the evidence supports it"),
  CONDITION_GRADE(
      choice("MINT", "EXCELLENT", "VERY_GOOD", "GOOD", "FAIR", "POOR"),
      "Overall condition visible in the photos, never what a seller claims"),
  DEFECT(
      choice(
          "CRACK",
          "KEYHOLE",
          "EDGE_DAMAGE",
          "DENT",
          "WARP",
          "SCRATCH",
          "CORROSION",
          "LOGO_WEAR",
          "OTHER"),
      "One visible defect; repeat the field for each. Say where it is in the evidence"),
  NOTES(text(4000), "Short neutral description of this cymbal"),
  SOURCE(
      choice(
          "FACEBOOK_MARKETPLACE",
          "EBAY",
          "ONLINE_RETAILER",
          "PRIVATE_SELLER",
          "FLEA_MARKET",
          "LOCAL_SHOP",
          "GIFT",
          "TRADE"),
      "Where it was bought"),
  ACQUIRED_ON(ProposedField::date, "ISO date of the purchase, not of the listing"),
  CURRENCY(ProposedField::currency, "ISO 4217 code. Leave it out if a symbol is ambiguous"),
  PRICE(amount(), "Price of the cymbal alone"),
  SHIPPING(amount(), "Shipping cost"),
  FEES_AND_TAXES(amount(), "Fees and taxes added to the price"),
  SELLER(text(300), "Name of the shop or seller"),
  ORDER_NUMBER(text(100), "Number of the order, exactly as written"),
  ADVERTISED_CONDITION(text(1000), "Condition in the seller's own words"),
  EXPECTED_FROM(
      ProposedField::date,
      "ISO date of the first day of the announced delivery, if it is a range. If the year is"
          + " missing, the first such day after the purchase"),
  EXPECTED_BY(
      ProposedField::date,
      "ISO date of the announced delivery, or its last day. If the year is missing, the first such"
          + " day after the purchase"),
  CARRIER(text(100), "Company that delivers the parcel"),
  TRACKING_NUMBER(text(100), "Tracking number of the parcel, exactly as written");

  @FunctionalInterface
  private interface Rule {
    /** The value in its usual form, or null when it makes no sense. */
    String apply(String value);
  }

  private final Rule rule;
  private final String meaning;

  ProposedField(Rule rule, String meaning) {
    this.rule = rule;
    this.meaning = meaning;
  }

  public String meaning() {
    return meaning;
  }

  /** The value in its usual form, or empty when it makes no sense for this field. */
  public Optional<String> normalize(String value) {
    return value == null || value.isBlank()
        ? Optional.empty()
        : Optional.ofNullable(rule.apply(value.strip()));
  }

  /** For describing the field to an analyst. Empty when any text will do. */
  public List<String> choices() {
    return rule instanceof OneOf oneOf ? oneOf.names() : List.of();
  }

  private record OneOf(List<String> names) implements Rule {
    @Override
    public String apply(String value) {
      String name = value.toUpperCase(Locale.ROOT);
      return names.contains(name) ? name : null;
    }
  }

  private static Rule choice(String... names) {
    return new OneOf(List.of(names));
  }

  private static Rule text(int maxLength) {
    return value -> value.length() <= maxLength ? value : null;
  }

  private static Rule amount() {
    return number("0", "999999999", 3);
  }

  private static Rule number(String min, String max, int decimals) {
    BigDecimal lowest = new BigDecimal(min);
    BigDecimal highest = new BigDecimal(max);
    return value -> {
      // Also keeps absurd exponents away from the arithmetic.
      if (!value.matches("\\d{1,12}(\\.\\d{1,6})?")) {
        return null;
      }
      BigDecimal number = new BigDecimal(value).stripTrailingZeros();
      return number.compareTo(lowest) < 0
              || number.compareTo(highest) > 0
              || number.scale() > decimals
          ? null
          : number.toPlainString();
    };
  }

  private static String date(String value) {
    try {
      return LocalDate.parse(value).toString();
    } catch (DateTimeParseException _) {
      return null;
    }
  }

  private static String currency(String value) {
    String code = value.toUpperCase(Locale.ROOT);
    try {
      return new Money(BigDecimal.ZERO, code).currency();
    } catch (DomainException _) {
      return null;
    }
  }
}
