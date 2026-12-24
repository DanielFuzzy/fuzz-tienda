package com.cymbalvault.valuation.application;

import com.cymbalvault.collection.api.CymbalDirectory;
import com.cymbalvault.collection.api.CymbalDirectory.CymbalReference;
import com.cymbalvault.shared.application.DomainEventPublisher;
import com.cymbalvault.shared.application.Outbox;
import com.cymbalvault.shared.domain.NotFoundException;
import com.cymbalvault.shared.domain.RuleViolationException;
import com.cymbalvault.valuation.domain.Valuation;
import com.cymbalvault.valuation.domain.ValuationRepository;
import java.time.Clock;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Commands on valuations. */
@Service
@Transactional
public class ValuationService {

  private final ValuationRepository valuations;
  private final CymbalDirectory cymbals;
  private final Outbox outbox;
  private final DomainEventPublisher events;
  private final Clock clock;

  ValuationService(
      ValuationRepository valuations,
      CymbalDirectory cymbals,
      Outbox outbox,
      DomainEventPublisher events,
      Clock clock) {
    this.valuations = valuations;
    this.cymbals = cymbals;
    this.outbox = outbox;
    this.events = events;
    this.clock = clock;
  }

  public UUID record(UUID cymbalId, Valuation.Details details) {
    requireInCollection(cymbalId);
    Valuation valuation = Valuation.record(cymbalId, details, clock.instant());
    valuations.add(valuation);
    outbox.add(ConversionJob.TOPIC, valuation.id());
    events.publishEventsOf(valuation);
    return valuation.id();
  }

  public void remove(UUID id) {
    requireEditable(id);
    valuations.remove(id, clock.instant());
  }

  /** Looks for a published rate again. */
  public void convertAgain(UUID id) {
    requireEditable(id);
    outbox.add(ConversionJob.TOPIC, id);
  }

  /** Every estimate is needed in the new currency. Conversions into earlier ones are kept. */
  public void convertAll() {
    valuations.findAll().forEach(each -> outbox.add(ConversionJob.TOPIC, each.id()));
  }

  private void requireEditable(UUID id) {
    Valuation valuation =
        valuations
            .findById(id)
            .orElseThrow(() -> new NotFoundException("valuation_not_found", "Valuation not found"));
    requireInCollection(valuation.cymbalId());
  }

  private void requireInCollection(UUID cymbalId) {
    CymbalReference cymbal =
        cymbals
            .find(cymbalId)
            .orElseThrow(() -> new NotFoundException("cymbal_not_found", "Cymbal not found"));
    if (cymbal.archived()) {
      throw new RuleViolationException(
          "cymbal_archived", "This cymbal is archived. Restore it before changing its valuations");
    }
  }
}
