package com.cymbalvault.storage.infrastructure;

import com.cymbalvault.collection.api.CymbalArchived;
import com.cymbalvault.storage.api.CymbalMoved;
import com.cymbalvault.storage.api.CymbalStoredInCompartment;
import com.cymbalvault.storage.application.PlanService;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Tells the plans what became of their cymbals, whichever page the owner used for it. Runs in the
 * transaction of the event.
 */
@Component
class PlanListener {

  private final PlanService plans;

  PlanListener(PlanService plans) {
    this.plans = plans;
  }

  @EventListener
  void on(CymbalStoredInCompartment event) {
    plans.placed(event.cymbalId());
  }

  @EventListener
  void on(CymbalMoved event) {
    if (event.toStackId() != null) {
      plans.placed(event.cymbalId());
    }
  }

  @EventListener
  void on(CymbalArchived event) {
    plans.forget(event.cymbalId());
  }
}
