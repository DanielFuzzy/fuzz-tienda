package com.cymbalvault.acquisition.application;

import com.cymbalvault.acquisition.api.AcquisitionDirectory;
import com.cymbalvault.acquisition.api.AcquisitionRecording;
import com.cymbalvault.acquisition.domain.Acquisition;
import com.cymbalvault.acquisition.domain.AcquisitionDetails;
import com.cymbalvault.acquisition.domain.AcquisitionRepository;
import com.cymbalvault.acquisition.domain.AcquisitionSource;
import com.cymbalvault.acquisition.domain.Conversion;
import com.cymbalvault.acquisition.domain.Cost;
import com.cymbalvault.acquisition.domain.Delivery;
import com.cymbalvault.collection.api.CymbalDirectory;
import com.cymbalvault.collection.api.CymbalDirectory.CymbalReference;
import com.cymbalvault.currency.api.ReportingCurrency;
import com.cymbalvault.shared.application.DomainEventPublisher;
import com.cymbalvault.shared.application.Outbox;
import com.cymbalvault.shared.domain.Choice;
import com.cymbalvault.shared.domain.ConflictException;
import com.cymbalvault.shared.domain.Money;
import com.cymbalvault.shared.domain.NotFoundException;
import com.cymbalvault.shared.domain.RuleViolationException;
import java.math.BigDecimal;
import java.time.Clock;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Commands on acquisitions. */
@Service
@Transactional
public class AcquisitionService implements AcquisitionDirectory, AcquisitionRecording {

  private static final BigDecimal MAX_RATE = new BigDecimal("1000000000");

  private final AcquisitionRepository acquisitions;
  private final DeliveryService deliveries;
  private final CymbalDirectory cymbals;
  private final ReportingCurrency reporting;
  private final Outbox outbox;
  private final DomainEventPublisher events;
  private final Clock clock;

  AcquisitionService(
      AcquisitionRepository acquisitions,
      DeliveryService deliveries,
      CymbalDirectory cymbals,
      ReportingCurrency reporting,
      Outbox outbox,
      DomainEventPublisher events,
      Clock clock) {
    this.acquisitions = acquisitions;
    this.deliveries = deliveries;
    this.cymbals = cymbals;
    this.reporting = reporting;
    this.outbox = outbox;
    this.events = events;
    this.clock = clock;
  }

  public UUID record(UUID cymbalId, AcquisitionDetails details) {
    requireInCollection(cymbalId);
    Acquisition acquisition = Acquisition.record(cymbalId, details, clock.instant());
    acquisitions.add(acquisition);
    outbox.add(ConversionJob.TOPIC, acquisition.id());
    events.publishEventsOf(acquisition);
    return acquisition.id();
  }

  @Override
  public UUID record(UUID cymbalId, NewAcquisition acquisition) {
    UUID id =
        record(
            cymbalId,
            new AcquisitionDetails(
                Choice.of(AcquisitionSource.class, acquisition.source(), "Source"),
                acquisition.sourceName(),
                acquisition.acquiredOn(),
                new Cost(
                    acquisition.currency(),
                    acquisition.price(),
                    acquisition.shipping(),
                    acquisition.feesAndTaxes()),
                acquisition.seller(),
                acquisition.listingUrl(),
                acquisition.advertisedCondition(),
                acquisition.notes()));
    NewDelivery delivery = acquisition.delivery();
    if (delivery != null) {
      deliveries.follow(
          id,
          new Delivery.Plan(
              delivery.shipped(),
              delivery.expectedFrom(),
              delivery.expectedBy(),
              delivery.carrier(),
              delivery.trackingNumber()));
    }
    return id;
  }

  public void correct(UUID id, long expectedVersion, AcquisitionDetails details) {
    Acquisition acquisition = loadEditable(id);
    acquisition.correct(details, expectedVersion, clock.instant());
    acquisitions.save(acquisition);
    outbox.add(ConversionJob.TOPIC, id);
    events.publishEventsOf(acquisition);
  }

  public void remove(UUID id) {
    Acquisition acquisition = loadEditable(id);
    acquisition.remove(clock.instant());
    acquisitions.save(acquisition);
  }

  /** Uses a rate from the owner, for example from a card statement, instead of a published one. */
  public void convertByHand(UUID id, String target, BigDecimal rate) {
    Acquisition acquisition = loadEditable(id);
    if (!reporting.current().equals(Optional.of(target))) {
      throw new ConflictException(
          "reporting_currency_changed", "The reporting currency was changed. Reload the page");
    }
    if (rate.signum() <= 0 || rate.compareTo(MAX_RATE) >= 0 || rate.scale() > 12) {
      throw new RuleViolationException(
          "rate_invalid", "The rate must be above zero, with at most 12 decimals");
    }
    Money total =
        acquisition
            .details()
            .cost()
            .total()
            .orElseThrow(() ->
                new RuleViolationException("price_unknown", "Enter the purchase price first"));
    acquisitions.saveConversion(
        id,
        Conversion.of(
            total,
            acquisition.details().acquiredOn(),
            target,
            rate,
            acquisition.details().acquiredOn(),
            "Entered by hand"));
  }

  /** Looks for a published rate again. Until one is found the conversion stays as it is. */
  public void convertAgain(UUID id) {
    loadEditable(id);
    outbox.add(ConversionJob.TOPIC, id);
  }

  /** Every amount is needed in the new currency. Conversions into earlier ones are kept. */
  public void convertAll() {
    acquisitions.findAll().forEach(each -> outbox.add(ConversionJob.TOPIC, each.id()));
  }

  @Override
  @Transactional(readOnly = true)
  public Optional<UUID> cymbalOf(UUID acquisitionId) {
    return acquisitions.findById(acquisitionId).map(Acquisition::cymbalId);
  }

  private Acquisition loadEditable(UUID id) {
    Acquisition acquisition =
        acquisitions
            .findById(id)
            .orElseThrow(
                () -> new NotFoundException("acquisition_not_found", "Acquisition not found"));
    requireInCollection(acquisition.cymbalId());
    return acquisition;
  }

  private void requireInCollection(UUID cymbalId) {
    CymbalReference cymbal =
        cymbals
            .find(cymbalId)
            .orElseThrow(() -> new NotFoundException("cymbal_not_found", "Cymbal not found"));
    if (cymbal.archived()) {
      throw new RuleViolationException(
          "cymbal_archived", "This cymbal is archived. Restore it before changing its acquisition");
    }
  }
}
