package com.cymbalvault.acquisition.api;

import com.cymbalvault.shared.domain.Money;
import java.util.Map;
import java.util.UUID;

/** Lets other modules compare with what was paid. */
public interface AcquisitionCosts {

  /**
   * What each cymbal cost altogether, in the reporting currency. Cymbals with an unknown or not yet
   * converted cost are absent. Empty without a reporting currency.
   */
  Map<UUID, Money> inReportingCurrency();
}
