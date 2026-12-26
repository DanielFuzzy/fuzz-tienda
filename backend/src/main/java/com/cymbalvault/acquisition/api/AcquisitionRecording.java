package com.cymbalvault.acquisition.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/** Lets another module record an acquisition that the owner has confirmed. */
public interface AcquisitionRecording {

  /** For something that has not arrived yet. */
  record NewDelivery(
      boolean shipped,
      LocalDate expectedFrom,
      LocalDate expectedBy,
      String carrier,
      String trackingNumber) {}

  /** Null means "not known", as everywhere in this module. Without a delivery it is here. */
  record NewAcquisition(
      String source,
      String sourceName,
      LocalDate acquiredOn,
      String currency,
      BigDecimal price,
      BigDecimal shipping,
      BigDecimal feesAndTaxes,
      String seller,
      String listingUrl,
      String advertisedCondition,
      String notes,
      NewDelivery delivery) {}

  UUID record(UUID cymbalId, NewAcquisition acquisition);
}
