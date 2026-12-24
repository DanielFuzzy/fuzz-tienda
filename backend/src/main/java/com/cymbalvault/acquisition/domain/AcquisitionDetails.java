package com.cymbalvault.acquisition.domain;

import com.cymbalvault.shared.domain.Text;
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
    listingUrl = Text.webAddress(listingUrl, "The listing address");
    advertisedCondition = Text.optional(advertisedCondition, "Advertised condition", 1000);
    notes = Text.optional(notes, "Notes", 2000);
  }
}
