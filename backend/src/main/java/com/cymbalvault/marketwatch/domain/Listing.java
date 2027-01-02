package com.cymbalvault.marketwatch.domain;

import com.cymbalvault.shared.domain.Text;
import java.math.BigDecimal;
import java.net.URI;
import java.net.URISyntaxException;
import java.time.Instant;
import java.util.Locale;
import java.util.Set;

/**
 * An item as a provider described it, in common words. Anything the provider didn't say stays null:
 * a shop sells new things without a seller or an auction, and nothing pretends otherwise.
 * Everything here is text of strangers and is shown, never followed.
 *
 * @param externalId the provider's own stable id, unique within its marketplace
 * @param url the provider's page, only when it is https on one of the provider's hosts
 * @param shippingTo where the shipping cost was asked for, or null when the provider wasn't told
 * @param listedAs on which shelf of the marketplace it is, or null when it didn't say
 */
public record Listing(
    String externalId,
    String url,
    String title,
    String imageUrl,
    ItemCondition condition,
    String conditionText,
    BigDecimal price,
    String currency,
    BigDecimal shippingCost,
    String shippingCurrency,
    Set<BuyingFormat> buyingFormats,
    String itemCountry,
    Instant listedAt,
    Instant endsAt,
    Availability availability,
    Destination shippingTo,
    ListedAs listedAs) {

  /** Without a place of delivery, so that its shipping cost is for no place in particular. */
  public Listing(
      String externalId,
      String url,
      String title,
      String imageUrl,
      ItemCondition condition,
      String conditionText,
      BigDecimal price,
      String currency,
      BigDecimal shippingCost,
      String shippingCurrency,
      Set<BuyingFormat> buyingFormats,
      String itemCountry,
      Instant listedAt,
      Instant endsAt,
      Availability availability) {
    this(
        externalId,
        url,
        title,
        imageUrl,
        condition,
        conditionText,
        price,
        currency,
        shippingCost,
        shippingCurrency,
        buyingFormats,
        itemCountry,
        listedAt,
        endsAt,
        availability,
        null,
        null);
  }

  public Listing {
    externalId = Text.shortened(externalId, 200);
    if (externalId == null) {
      throw new IllegalArgumentException("A listing needs the id of its provider");
    }
    title = Text.shortened(title, 300);
    conditionText = Text.shortened(conditionText, 120);
    buyingFormats = buyingFormats == null ? Set.of() : Set.copyOf(buyingFormats);
    availability = availability == null ? Availability.AVAILABLE : availability;
    itemCountry = itemCountry == null ? null : Text.shortened(itemCountry, 2);
    currency = currency == null ? null : currency.toUpperCase(Locale.ROOT);
    shippingCurrency = shippingCurrency == null ? null : shippingCurrency.toUpperCase(Locale.ROOT);
  }

  /** The same listing, with its shipping cost asked for this place. */
  public Listing shippedTo(Destination place) {
    return new Listing(
        externalId,
        url,
        title,
        imageUrl,
        condition,
        conditionText,
        price,
        currency,
        shippingCost,
        shippingCurrency,
        buyingFormats,
        itemCountry,
        listedAt,
        endsAt,
        availability,
        place,
        listedAs);
  }

  /** The same listing at another price, such as one that the owner offers. */
  public Listing pricedAt(BigDecimal amount) {
    return new Listing(
        externalId,
        url,
        title,
        imageUrl,
        condition,
        conditionText,
        amount,
        currency,
        shippingCost,
        shippingCurrency,
        buyingFormats,
        itemCountry,
        listedAt,
        endsAt,
        availability,
        shippingTo,
        listedAs);
  }

  /** The same listing, on this shelf of the marketplace. */
  public Listing listedAs(ListedAs shelf) {
    return new Listing(
        externalId,
        url,
        title,
        imageUrl,
        condition,
        conditionText,
        price,
        currency,
        shippingCost,
        shippingCurrency,
        buyingFormats,
        itemCountry,
        listedAt,
        endsAt,
        availability,
        shippingTo,
        shelf);
  }

  /**
   * Keeps an address only when it is https and its host is one of the given domains or below one of
   * them, so that a listing can't send the owner anywhere else.
   */
  public static String safeAddress(String address, Set<String> domains) {
    if (address == null || address.length() > 2000) {
      return null;
    }
    try {
      URI uri = new URI(address);
      String host = uri.getHost();
      if (!"https".equalsIgnoreCase(uri.getScheme()) || host == null || uri.getUserInfo() != null) {
        return null;
      }
      String lower = host.toLowerCase(Locale.ROOT);
      for (String domain : domains) {
        if (lower.equals(domain) || lower.endsWith("." + domain)) {
          return address;
        }
      }
    } catch (URISyntaxException _) {
      // Not an address at all.
    }
    return null;
  }
}
