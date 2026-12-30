package com.cymbalvault.collection.api;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * What the owner wants to ask for a cymbal. No cymbal is registered without it. Implemented by the
 * module that suggests prices, and called in the transaction of the registration.
 */
public interface SellingPrices {

  /**
   * Gives the cymbal the price that was approved for its draft, with everything it was based on.
   * Refuses when there is none, or when it was approved for another model or condition.
   */
  void adopt(UUID draftId, UUID cymbalId);

  /** For a cymbal without a draft. */
  void approve(UUID cymbalId, BigDecimal pesos);
}
