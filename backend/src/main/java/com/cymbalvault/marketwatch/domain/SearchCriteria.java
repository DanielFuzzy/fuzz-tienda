package com.cymbalvault.marketwatch.domain;

import com.cymbalvault.shared.domain.Money;
import com.cymbalvault.shared.domain.RuleViolationException;
import com.cymbalvault.shared.domain.Text;
import java.math.BigDecimal;
import java.util.EnumSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * What the owner looks for, in words that belong to no marketplace. Each provider says which of
 * them it can use.
 *
 * @param size free text such as "18 in", because every kind of equipment measures differently
 * @param currency of the prices, needed only with a price
 * @param itemCountry where the item is, as an ISO 3166 code
 * @param shipsToCountry where it has to be sent
 * @param buyingFormats empty for any
 * @param leftOut words that a find must not have in its title, checked here and not by the provider
 */
public record SearchCriteria(
    EquipmentCategory category,
    String keywords,
    String brand,
    String model,
    String size,
    ItemCondition minCondition,
    BigDecimal minPrice,
    BigDecimal maxPrice,
    String currency,
    String itemCountry,
    String shipsToCountry,
    String shipsToPostalCode,
    Set<BuyingFormat> buyingFormats,
    LeftOut leftOut) {

  private static final Pattern COUNTRY = Pattern.compile("[A-Z]{2}");
  private static final Pattern POSTAL_CODE = Pattern.compile("[A-Za-z0-9 -]{2,12}");

  /** Without words to leave out. */
  public SearchCriteria(
      EquipmentCategory category,
      String keywords,
      String brand,
      String model,
      String size,
      ItemCondition minCondition,
      BigDecimal minPrice,
      BigDecimal maxPrice,
      String currency,
      String itemCountry,
      String shipsToCountry,
      String shipsToPostalCode,
      Set<BuyingFormat> buyingFormats) {
    this(
        category,
        keywords,
        brand,
        model,
        size,
        minCondition,
        minPrice,
        maxPrice,
        currency,
        itemCountry,
        shipsToCountry,
        shipsToPostalCode,
        buyingFormats,
        LeftOut.NOTHING);
  }

  public SearchCriteria {
    if (category == null) {
      throw new RuleViolationException("scout_category_required", "Choose a kind of equipment");
    }
    keywords = Text.optional(keywords, "Keywords", 200);
    brand = Text.optional(brand, "Brand", 80);
    model = Text.optional(model, "Model", 120);
    size = Text.optional(size, "Size", 40);
    if (keywords == null && brand == null && model == null) {
      throw new RuleViolationException(
          "scout_words_required", "Enter keywords, a brand or a model");
    }
    if (minPrice != null && minPrice.signum() < 0 || maxPrice != null && maxPrice.signum() < 0) {
      throw new RuleViolationException("scout_price_negative", "Prices can't be negative");
    }
    if (minPrice != null && maxPrice != null && minPrice.compareTo(maxPrice) > 0) {
      throw new RuleViolationException(
          "scout_price_range", "The lowest price can't be above the highest");
    }
    currency = Text.optional(currency, "Currency", 3);
    if (currency != null) {
      currency = currency.toUpperCase(Locale.ROOT);
      Money.currency(currency);
    }
    if ((minPrice != null || maxPrice != null) && currency == null) {
      throw new RuleViolationException(
          "scout_currency_required", "Choose the currency of the prices");
    }
    itemCountry = country(itemCountry, "Item location");
    shipsToCountry = country(shipsToCountry, "Ships to");
    shipsToPostalCode = Text.optional(shipsToPostalCode, "Postal code", 12);
    if (shipsToPostalCode != null) {
      if (!POSTAL_CODE.matcher(shipsToPostalCode).matches()) {
        throw new RuleViolationException("scout_postal_code", "The postal code is not valid");
      }
      if (shipsToCountry == null) {
        throw new RuleViolationException(
            "scout_postal_code_country", "A postal code needs the country it belongs to");
      }
    }
    buyingFormats =
        buyingFormats == null || buyingFormats.isEmpty()
            ? Set.of()
            : Set.copyOf(EnumSet.copyOf(buyingFormats));
    leftOut = leftOut == null ? LeftOut.NOTHING : leftOut;
    for (String asked : new String[] {brand, model, size, keywords}) {
      if (leftOut.in(asked).isPresent()) {
        throw new RuleViolationException(
            "scout_left_out_searched", "A word that you search for can't be left out");
      }
    }
  }

  private static String country(String value, String field) {
    String code = Text.optional(value, field, 60);
    if (code == null) {
      return null;
    }
    code = code.toUpperCase(Locale.ROOT);
    if (!COUNTRY.matcher(code).matches()) {
      throw new RuleViolationException("scout_country", field + " needs a two-letter country code");
    }
    return code;
  }

  /** Brand, model, size and keywords, in that order, for a search by words. */
  public String words() {
    return Stream.of(brand, model, size, keywords)
        .filter(part -> part != null)
        .collect(Collectors.joining(" "));
  }

  public boolean hasPrice() {
    return minPrice != null || maxPrice != null;
  }
}
