package com.cymbalvault.shared.infrastructure;

import com.cymbalvault.shared.application.DomainEventPublisher;
import com.cymbalvault.shared.domain.AggregateRoot;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

/**
 * Dispatches events in-process. Listeners that must not see rolled-back state should use
 * {@code @TransactionalEventListener}. Work that has to survive a restart belongs in the
 * transactional outbox instead (ADR 0004).
 */
@Component
class SpringDomainEventPublisher implements DomainEventPublisher {

  private final ApplicationEventPublisher delegate;

  SpringDomainEventPublisher(ApplicationEventPublisher delegate) {
    this.delegate = delegate;
  }

  @Override
  public void publishEventsOf(AggregateRoot aggregate) {
    aggregate.pullEvents().forEach(delegate::publishEvent);
  }
}
