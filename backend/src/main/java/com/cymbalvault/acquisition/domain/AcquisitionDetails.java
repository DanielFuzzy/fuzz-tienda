package com.cymbalvault.acquisition.domain;

import com.cymbalvault.shared.domain.RuleViolationException;
import com.cymbalvault.shared.domain.Text;
import java.net.URI;
import java.net.URISyntaxException;
import java.time.LocalDate;
import java.util.Objects;

/**
 * Everything the owner knows about an acquisition. The advertised condition is what the seller
 * claimed. What the owner sees is a condition assessment of the cymbal instead.
 */
public record AcquisitionDetails(
    AcquisitionSource source,
    String sourceName,
    LocalDate acquiredOn,
    Cost cost,
    String seller,
    String listingUrl,
    String advertisedCondition,
    String notes) {

  public AcquisitionDetails {
    Objects.requireNonNull(source);
    Objects.requireNonNull(cost);
    sourceName =
        source == AcquisitionSource.OTHER ? Text.required(sourceName, "Source", 200) : null;
    seller = Text.optional(seller, "Seller", 300);
    listingUrl = webAddress(listingUrl);
    advertisedCondition = Text.optional(advertisedCondition, "Advertised condition", 1000);
    notes = Text.optional(notes, "Notes", 2000);
  }

  /** The interface shows the address as a link, so nothing but a web page is allowed. */
  private static String webAddress(String value) {
    String text = Text.optional(value, "Listing address", 2000);
    if (text == null) {
      return null;
    }
    try {
      URI uri = new URI(text);
      if (("https".equalsIgnoreCase(uri.getScheme()) || "http".equalsIgnoreCase(uri.getScheme()))
          && uri.getHost() != null) {
        return text;
      }
    } catch (URISyntaxException _) {
      // Reported below.
    }
    throw new RuleViolationException(
        "listing_url_invalid", "The listing address must start with https:// or http://");
  }
}
