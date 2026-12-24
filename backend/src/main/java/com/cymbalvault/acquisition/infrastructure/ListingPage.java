package com.cymbalvault.acquisition.infrastructure;

import com.cymbalvault.acquisition.application.ListingReader.Listing;
import com.cymbalvault.acquisition.domain.AcquisitionSource;
import com.cymbalvault.shared.domain.DomainException;
import com.cymbalvault.shared.domain.Money;
import java.math.BigDecimal;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Reads the machine-readable part of a product page: schema.org data first, then meta tags. It
 * never guesses from the visible text, because a wrong price is worse than none.
 */
final class ListingPage {

  private static final Pattern PLAIN_NUMBER = Pattern.compile("\\d{1,9}(\\.\\d{1,4})?");
  private static final Pattern CONDITION = Pattern.compile("(\\w+?)Condition$");

  private final Document page;
  private final List<JsonNode> products = new ArrayList<>();

  ListingPage(Document page, JsonMapper json) {
    this.page = page;
    for (Element script : page.select("script[type=application/ld+json]")) {
      try {
        collectProducts(json.readTree(script.data()), 0);
      } catch (JacksonException _) {
        // Shops publish broken data too. The meta tags may still help.
      }
    }
  }

  /**
   * Empty when the page states neither a price nor a product. A bare title is often a login page.
   */
  Optional<Listing> read() {
    JsonNode product = products.isEmpty() ? null : products.getFirst();
    JsonNode offer = product == null ? null : first(product.path("offers"));
    String title = or(text(product, "name"), meta("og:title"));
    Money price =
        money(text(offer, "price"), text(offer, "priceCurrency"))
            .or(() -> money(meta("product:price:amount"), meta("product:price:currency")))
            .or(() -> money(meta("og:price:amount"), meta("og:price:currency")))
            .orElse(null);
    if (product == null && price == null) {
      return Optional.empty();
    }
    JsonNode seller = offer == null ? null : first(offer.path("seller"));
    return Optional.of(
        new Listing(
            source(),
            shorten(title, 300),
            price == null ? null : price.amount(),
            price == null ? null : price.currency(),
            shorten(or(text(seller, "name"), meta("og:site_name")), 300),
            condition(or(text(offer, "itemCondition"), text(product, "itemCondition")))));
  }

  private AcquisitionSource source() {
    String host = URI.create(page.location()).getHost();
    return host != null && host.matches("(.+\\.)?ebay\\.[a-z.]+")
        ? AcquisitionSource.EBAY
        : AcquisitionSource.ONLINE_RETAILER;
  }

  private void collectProducts(JsonNode node, int depth) {
    if (depth > 6) {
      return;
    }
    if (node.isArray()) {
      node.forEach(child -> collectProducts(child, depth + 1));
    } else if (node.isObject()) {
      JsonNode type = node.path("@type");
      if (type.isArray()
          ? type.toString().contains("\"Product\"")
          : "Product".equals(type.asString(""))) {
        products.add(node);
      }
      collectProducts(node.path("@graph"), depth + 1);
      collectProducts(node.path("mainEntity"), depth + 1);
    }
  }

  private static JsonNode first(JsonNode node) {
    return node.isArray() ? node.path(0) : node;
  }

  private static String text(JsonNode node, String field) {
    JsonNode value = node == null ? null : node.path(field);
    return value == null || !value.isValueNode() || value.isNull()
        ? null
        : blankToNull(value.asString());
  }

  private String meta(String name) {
    Element tag = page.selectFirst("meta[property=" + name + "], meta[name=" + name + "]");
    return tag == null ? null : blankToNull(tag.attr("content"));
  }

  /** Accepts only an unambiguous number. "1.299,00" or "from 99" stays empty. */
  private static Optional<Money> money(String amount, String currency) {
    if (amount == null || currency == null || !PLAIN_NUMBER.matcher(amount).matches()) {
      return Optional.empty();
    }
    try {
      return Optional.of(new Money(new BigDecimal(amount), currency.toUpperCase(Locale.ROOT)));
    } catch (DomainException _) {
      return Optional.empty();
    }
  }

  /** Turns "https://schema.org/UsedCondition" into "Used". */
  private static String condition(String value) {
    if (value == null) {
      return null;
    }
    Matcher schema = CONDITION.matcher(value);
    return schema.find() ? schema.group(1) : value.contains("/") ? null : shorten(value, 200);
  }

  private static String or(String first, String second) {
    return first != null ? first : second;
  }

  private static String blankToNull(String value) {
    return value == null || value.isBlank() ? null : value.strip();
  }

  private static String shorten(String value, int length) {
    return value == null || value.length() <= length ? value : value.substring(0, length);
  }
}
