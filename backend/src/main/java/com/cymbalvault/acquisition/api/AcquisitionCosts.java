package com.cymbalvault.acquisition.api;

import com.cymbalvault.shared.domain.Money;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Lets other modules compare with what was paid. */
public interface AcquisitionCosts {

  /**
   * What each cymbal cost altogether, in the reporting currency. Cymbals with an unknown or not yet
   * converted cost are absent. Empty without a reporting currency.
   */
  Map<UUID, Money> inReportingCurrency();

  /**
   * One purchase of a cymbal.
   *
   * @param acquiredOn null when it is unknown
   * @param total price, shipping, fees and taxes as far as they are known, or null without a price
   * @param complete false when one of them is unknown
   * @param converted the total in the wanted currency when that was already worked out, also with a
   *     rate the owner entered, or null
   */
  record Purchase(
      LocalDate acquiredOn,
      Money total,
      boolean complete,
      Money converted,
      BigDecimal rate,
      LocalDate rateDate,
      String rateSource) {}

  List<Purchase> purchasesOf(UUID cymbalId, String currency);
}
