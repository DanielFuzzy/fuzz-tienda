package com.cymbalvault.shared.application;

import com.cymbalvault.shared.domain.AggregateRoot;

/** Port through which use cases publish the events raised by an aggregate. */
public interface DomainEventPublisher {

  void publishEventsOf(AggregateRoot aggregate);
}
