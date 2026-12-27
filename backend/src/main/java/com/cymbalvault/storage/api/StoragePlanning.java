package com.cymbalvault.storage.api;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * Lets another module have places planned for cymbals that are about to be registered together. A
 * plan is only a proposal: nothing enters a drawer before the owner confirms that it stands there.
 */
public interface StoragePlanning {

  /**
   * A described cymbal of the batch.
   *
   * @param key names it before it is registered, and never changes
   * @param cymbalId null until it is registered
   * @param weightGrams null when it is unknown
   */
  record PlannedArrival(
      UUID key,
      UUID cymbalId,
      String name,
      String type,
      BigDecimal diameterInches,
      Integer weightGrams,
      boolean weightMeasured) {}

  /**
   * Brings the plan in line with the batch, and makes one if there is none. Joins the caller's
   * transaction. Calling it again without a change changes nothing.
   *
   * @param complete whether every cymbal of the batch is described
   */
  void update(UUID planId, List<PlannedArrival> batch, boolean complete);

  /**
   * Nobody else will join the batch. Looks for places that suit all of them together, unless some
   * have been put away already. Does nothing when there is no such plan.
   */
  void settle(UUID planId);

  /** Does nothing when there is no such plan. */
  void cancel(UUID planId);
}
