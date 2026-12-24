package com.cymbalvault.identity.application;

import com.cymbalvault.collection.api.CymbalDirectory;
import com.cymbalvault.collection.api.CymbalDirectory.CymbalReference;
import com.cymbalvault.identity.domain.QrLabel;
import com.cymbalvault.identity.domain.QrLabelRepository;
import com.cymbalvault.identity.domain.QrPayload;
import com.cymbalvault.identity.domain.VaultAddress;
import com.cymbalvault.shared.application.DomainEventPublisher;
import com.cymbalvault.shared.domain.ConflictException;
import com.cymbalvault.shared.domain.NotFoundException;
import com.cymbalvault.shared.domain.RuleViolationException;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.stream.IntStream;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Commands on QR labels. */
@Service
@Transactional
public class QrLabelService {

  private final QrLabelRepository labels;
  private final CymbalDirectory cymbals;
  private final VaultAddress vault;
  private final DomainEventPublisher events;
  private final Clock clock;

  QrLabelService(
      QrLabelRepository labels,
      CymbalDirectory cymbals,
      VaultAddress vault,
      DomainEventPublisher events,
      Clock clock) {
    this.labels = labels;
    this.cymbals = cymbals;
    this.vault = vault;
    this.events = events;
    this.clock = clock;
  }

  /** Creates available labels, for example to print a sheet in advance. */
  public List<UUID> generate(int count) {
    return IntStream.range(0, count)
        .mapToObj(_ -> store(QrLabel.generate(vault, clock.instant())))
        .toList();
  }

  public UUID registerPreprinted(QrPayload payload) {
    if (labels.findByPayload(payload).isPresent()) {
      throw new ConflictException("label_exists", "This code is already registered");
    }
    return store(QrLabel.preprinted(payload, vault, clock.instant()));
  }

  /** Generates a label for a cymbal. */
  public UUID generateFor(UUID cymbalId, PreviousLabel previous) {
    return link(QrLabel.generate(vault, clock.instant()), cymbalId, previous);
  }

  /** Links the scanned label to a cymbal, registering it first when it is new to the vault. */
  public UUID linkScanned(QrPayload payload, UUID cymbalId, PreviousLabel previous) {
    QrLabel label =
        labels
            .findByPayload(payload)
            .orElseGet(() -> QrLabel.preprinted(payload, vault, clock.instant()));
    return link(label, cymbalId, previous);
  }

  public void assign(UUID labelId, UUID cymbalId, PreviousLabel previous) {
    link(load(labelId), cymbalId, previous);
  }

  public void unassign(UUID labelId) {
    change(labelId, QrLabel::unassign);
  }

  public void markLost(UUID labelId) {
    change(labelId, QrLabel::markLost);
  }

  public void markFound(UUID labelId) {
    change(labelId, QrLabel::markFound);
  }

  public void retire(UUID labelId) {
    change(labelId, QrLabel::retire);
  }

  private UUID link(QrLabel label, UUID cymbalId, PreviousLabel previous) {
    CymbalReference cymbal =
        cymbals
            .find(cymbalId)
            .orElseThrow(() -> new NotFoundException("cymbal_not_found", "Cymbal not found"));
    if (cymbal.archived()) {
      throw new RuleViolationException(
          "cymbal_archived", "This cymbal is archived. Restore it before labelling it");
    }
    Instant now = clock.instant();
    labels
        .findByCymbal(cymbalId)
        .filter(current -> !current.id().equals(label.id()))
        .ifPresent(current -> {
          release(current, previous, now);
          store(current);
        });
    label.assignTo(cymbalId, now);
    return store(label);
  }

  private static void release(QrLabel current, PreviousLabel previous, Instant now) {
    switch (previous) {
      case null ->
          throw new ConflictException(
              "cymbal_has_label", "This cymbal already has a label. Say what happened to it");
      case REUSE -> current.unassign(now);
      case LOST -> current.markLost(now);
      case RETIRE -> current.retire(now);
    }
  }

  private void change(UUID id, BiConsumer<QrLabel, Instant> action) {
    QrLabel label = load(id);
    action.accept(label, clock.instant());
    store(label);
  }

  private UUID store(QrLabel label) {
    labels.save(label);
    events.publishEventsOf(label);
    return label.id();
  }

  private QrLabel load(UUID id) {
    return labels
        .findById(id)
        .orElseThrow(() -> new NotFoundException("label_not_found", "Label not found"));
  }
}
