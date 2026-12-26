package com.cymbalvault.storage.application;

import com.cymbalvault.shared.domain.DomainException;
import com.cymbalvault.storage.application.PlanViews.PlacedView;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Confirms that planned cymbals were put away, one or many at once. Each one is a transaction of
 * its own, so that a problem with one does not undo the others.
 */
@Service
public class PlacementChecklist {

  private static final Logger log = LoggerFactory.getLogger(PlacementChecklist.class);

  private final PlanService plans;
  private final TransactionTemplate transaction;

  PlacementChecklist(PlanService plans, PlatformTransactionManager transactions) {
    this.plans = plans;
    this.transaction = new TransactionTemplate(transactions);
  }

  public List<PlacedView> confirm(UUID planId, List<UUID> keys) {
    return keys.stream()
        .distinct()
        .map(key -> new PlacedView(key, problemWith(planId, key)))
        .toList();
  }

  private String problemWith(UUID planId, UUID key) {
    try {
      transaction.executeWithoutResult(_ -> plans.putAway(planId, key));
      return null;
    } catch (DomainException exception) {
      return exception.getMessage();
    } catch (RuntimeException exception) {
      log.warn("Cymbal {} of plan {} could not be put away", key, planId, exception);
      return "This could not be saved. Try it again";
    }
  }
}
