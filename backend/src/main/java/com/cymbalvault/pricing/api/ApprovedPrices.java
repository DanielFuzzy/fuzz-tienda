package com.cymbalvault.pricing.api;

import com.cymbalvault.shared.domain.Money;
import java.util.Collection;
import java.util.Map;
import java.util.UUID;

/** The selling prices that the owner approved for Mexico, which buyers may see. */
public interface ApprovedPrices {

  /**
   * By cymbal, only what the owner approved on the latest suggestion. Absent where it waits for a
   * decision, was rejected, or was never worked out.
   */
  Map<UUID, Money> inMexico(Collection<UUID> cymbalIds);
}
