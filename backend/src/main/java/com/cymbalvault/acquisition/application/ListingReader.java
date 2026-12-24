package com.cymbalvault.acquisition.application;

import com.cymbalvault.acquisition.domain.AcquisitionSource;
import java.math.BigDecimal;

/** Port that reads what a shop or marketplace page says about itself. */
public interface ListingReader {

  /**
   * Suggestions for a form, never facts. Anything the page doesn't state is null.
   *
   * @param condition the condition as advertised
   */
  record Listing(
      AcquisitionSource source,
      String title,
      BigDecimal price,
      String currency,
      String seller,
      String condition) {}

  /** Fails with a rule violation when the page is refused, unreachable or says nothing useful. */
  Listing read(String url);
}
