package com.cymbalvault.acquisition.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/** Lets another module record an acquisition that the owner has confirmed. */
public interface AcquisitionRecording {

  /** Null means "not known", as everywhere in this module. */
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
      String notes) {}

  UUID record(UUID cymbalId, NewAcquisition acquisition);
}
