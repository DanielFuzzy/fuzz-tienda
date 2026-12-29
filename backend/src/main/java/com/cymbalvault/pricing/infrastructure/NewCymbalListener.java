package com.cymbalvault.pricing.infrastructure;

import com.cymbalvault.acquisition.api.AcquisitionRecorded;
import com.cymbalvault.collection.api.ConditionAssessed;
import com.cymbalvault.collection.api.CymbalRegistered;
import com.cymbalvault.pricing.application.AutomaticSuggestion;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/** Notices a new cymbal, and what becomes known about it afterwards. */
@Component
class NewCymbalListener {

  private final AutomaticSuggestion automatic;

  NewCymbalListener(AutomaticSuggestion automatic) {
    this.automatic = automatic;
  }

  @EventListener
  void on(CymbalRegistered event) {
    automatic.consider(event.cymbalId());
  }

  @EventListener
  void on(ConditionAssessed event) {
    automatic.consider(event.cymbalId());
  }

  @EventListener
  void on(AcquisitionRecorded event) {
    automatic.consider(event.cymbalId());
  }
}
