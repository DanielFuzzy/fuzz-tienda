package com.cymbalvault.storage.application;

import com.cymbalvault.collection.api.CymbalDirectory;
import com.cymbalvault.collection.api.CymbalDirectory.PhysicalFacts;
import com.cymbalvault.shared.application.DomainEventPublisher;
import com.cymbalvault.shared.domain.ConflictException;
import com.cymbalvault.shared.domain.NotFoundException;
import com.cymbalvault.shared.domain.RuleViolationException;
import com.cymbalvault.storage.domain.CymbalFacts;
import com.cymbalvault.storage.domain.StackSettings;
import com.cymbalvault.storage.domain.StorageUnit;
import com.cymbalvault.storage.domain.StorageUnitRepository;
import com.cymbalvault.storage.domain.UnitDetails;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Commands on storage units and on the cymbals in them. */
@Service
@Transactional
public class StorageService {

  private final StorageUnitRepository units;
  private final DrawerService drawers;
  private final CymbalDirectory cymbals;
  private final DomainEventPublisher events;
  private final Clock clock;

  StorageService(
      StorageUnitRepository units,
      DrawerService drawers,
      CymbalDirectory cymbals,
      DomainEventPublisher events,
      Clock clock) {
    this.units = units;
    this.drawers = drawers;
    this.cymbals = cymbals;
    this.events = events;
    this.clock = clock;
  }

  /** Creates a unit with its first stacks, as one step. */
  public UUID createUnit(UnitDetails details, List<StackSettings> stacks) {
    requireFreeName(details.name(), null);
    StorageUnit unit = StorageUnit.create(details);
    for (StackSettings settings : stacks) {
      requireKnownTypes(settings);
      unit.addStack(settings);
    }
    store(unit);
    return unit.id();
  }

  public void changeUnit(UUID unitId, long expectedVersion, UnitDetails details) {
    StorageUnit unit = load(unitId);
    unit.requireVersion(expectedVersion);
    requireFreeName(details.name(), unitId);
    unit.change(details, factsOf(unit));
    store(unit);
  }

  public void removeUnit(UUID unitId) {
    StorageUnit unit = load(unitId);
    unit.requireEmpty();
    units.remove(unit, clock.instant());
  }

  public UUID addStack(UUID unitId, StackSettings settings) {
    requireKnownTypes(settings);
    StorageUnit unit = load(unitId);
    UUID stackId = unit.addStack(settings);
    store(unit);
    return stackId;
  }

  public void changeStack(UUID unitId, UUID stackId, long expectedVersion, StackSettings settings) {
    requireKnownTypes(settings);
    StorageUnit unit = load(unitId);
    unit.requireVersion(expectedVersion);
    unit.changeStack(stackId, settings, factsOf(unit));
    store(unit);
  }

  public void removeStack(UUID unitId, UUID stackId) {
    StorageUnit unit = load(unitId);
    unit.removeStack(stackId);
    store(unit);
  }

  /**
   * Records a move the owner has made. The version ties it to the picture of the unit the owner was
   * looking at, because a position means nothing once the stack has changed.
   */
  public void confirmMove(UUID cymbalId, UUID stackId, int position, long expectedVersion) {
    PhysicalFacts facts =
        Optional.ofNullable(cymbals.physicalFacts(List.of(cymbalId)).get(cymbalId))
            .orElseThrow(() -> new NotFoundException("cymbal_not_found", "Cymbal not found"));
    if (facts.cymbal().archived()) {
      throw new RuleViolationException(
          "cymbal_archived", "This cymbal is archived. Restore it before storing it");
    }
    StorageUnit target =
        units
            .findByStack(stackId)
            .orElseThrow(() -> new NotFoundException("stack_not_found", "Stack not found"));
    target.requireVersion(expectedVersion);

    drawers.leaveForStack(cymbalId, stackId);
    UUID fromOtherUnit = null;
    Optional<StorageUnit> source =
        units.findByCymbal(cymbalId).filter(unit -> !unit.id().equals(target.id()));
    if (source.isPresent()) {
      fromOtherUnit = source.get().handOver(cymbalId);
      store(source.get());
    }
    CymbalFacts cymbal = CymbalMeasurements.translate(facts);
    target.place(cymbal, stackId, position, fromOtherUnit, factsOf(target), clock.instant());
    store(target);
  }

  public void confirmTakenOut(UUID cymbalId) {
    if (!release(cymbalId)) {
      throw new RuleViolationException("cymbal_not_stored", "This cymbal is not stored anywhere");
    }
  }

  /** Frees the place of a cymbal, if it has one. */
  public boolean release(UUID cymbalId) {
    Optional<StorageUnit> unit = units.findByCymbal(cymbalId);
    unit.ifPresent(found -> {
      found.takeOut(cymbalId, clock.instant());
      store(found);
    });
    return unit.isPresent();
  }

  private Map<UUID, CymbalFacts> factsOf(StorageUnit unit) {
    return CymbalMeasurements.of(cymbals, List.of(unit));
  }

  private void requireFreeName(String name, UUID except) {
    if (units.findAll().stream()
        .anyMatch(
            unit -> !unit.id().equals(except) && unit.details().name().equalsIgnoreCase(name))) {
      throw new ConflictException("unit_exists", "There is already a storage unit with that name");
    }
  }

  private void requireKnownTypes(StackSettings settings) {
    if (!cymbals.types().containsAll(settings.allowedTypes())) {
      throw new RuleViolationException("cymbal_type_unknown", "Unknown cymbal type");
    }
  }

  private void store(StorageUnit unit) {
    Instant now = clock.instant();
    units.save(unit, now);
    events.publishEventsOf(unit);
  }

  private StorageUnit load(UUID id) {
    return units
        .findById(id)
        .orElseThrow(() -> new NotFoundException("unit_not_found", "Storage unit not found"));
  }
}
