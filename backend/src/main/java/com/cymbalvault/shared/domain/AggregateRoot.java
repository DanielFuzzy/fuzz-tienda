package com.cymbalvault.shared.domain;

import java.util.ArrayList;
import java.util.List;

/** Collects the events an aggregate raises until the application layer publishes them. */
public abstract class AggregateRoot {

  private final List<DomainEvent> pendingEvents = new ArrayList<>();

  protected void raise(DomainEvent event) {
    pendingEvents.add(event);
  }

  /** Returns the pending events and clears them, so that each event is published once. */
  public List<DomainEvent> pullEvents() {
    List<DomainEvent> events = List.copyOf(pendingEvents);
    pendingEvents.clear();
    return events;
  }
}
