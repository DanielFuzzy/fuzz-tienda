package com.cymbalvault.storage.application;

import com.cymbalvault.collection.api.CymbalDirectory;
import com.cymbalvault.collection.api.CymbalDirectory.PhysicalFacts;
import com.cymbalvault.shared.application.DomainEventPublisher;
import com.cymbalvault.shared.domain.NotFoundException;
import com.cymbalvault.shared.domain.RuleViolationException;
import com.cymbalvault.storage.application.MovementLog.TakenOut;
import com.cymbalvault.storage.domain.CompartmentLimits;
import com.cymbalvault.storage.domain.DrawerSettings;
import com.cymbalvault.storage.domain.StorageCompartment;
import com.cymbalvault.storage.domain.StorageDrawer;
import com.cymbalvault.storage.domain.StorageDrawer.Origin;
import com.cymbalvault.storage.domain.StorageDrawerRepository;
import com.cymbalvault.storage.domain.StorageMovement.Kind;
import com.cymbalvault.storage.domain.StorageMovement.Place;
import com.cymbalvault.storage.domain.StorageUnit;
import com.cymbalvault.storage.domain.StorageUnitRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Records what the owner has done with the cymbals in the two drawers. */
@Service
@Transactional
public class DrawerService {

  private final StorageDrawerRepository drawers;
  private final StorageUnitRepository units;
  private final MovementLog movements;
  private final CymbalDirectory cymbals;
  private final DomainEventPublisher events;
  private final Clock clock;

  DrawerService(
      StorageDrawerRepository drawers,
      StorageUnitRepository units,
      MovementLog movements,
      CymbalDirectory cymbals,
      DomainEventPublisher events,
      Clock clock) {
    this.drawers = drawers;
    this.units = units;
    this.movements = movements;
    this.cymbals = cymbals;
    this.events = events;
    this.clock = clock;
  }

  public void change(UUID drawerId, long expectedVersion, DrawerSettings settings) {
    StorageDrawer drawer = load(drawerId);
    drawer.requireVersion(expectedVersion);
    drawer.change(settings);
    store(drawer);
  }

  public void limit(
      UUID drawerId, int compartment, long expectedVersion, CompartmentLimits limits) {
    StorageDrawer drawer = load(drawerId);
    drawer.requireVersion(expectedVersion);
    drawer.limit(compartment, limits);
    store(drawer);
  }

  /**
   * Records that the cymbal now stands in the given compartment, wherever it was before. The
   * version ties it to the picture the owner was looking at, because an index means nothing once
   * the compartment has changed.
   */
  public void confirmPlaced(
      UUID cymbalId,
      UUID drawerId,
      int compartment,
      int frontToBack,
      long expectedVersion,
      String reason) {
    put(cymbalId, drawerId, compartment, frontToBack, expectedVersion, reason, Origin.NOT_STORED);
  }

  /** Records that a cymbal that was taken out is back where it was, as far as that is possible. */
  public void confirmReturned(UUID cymbalId, long expectedVersion, String reason) {
    TakenOut place =
        movements
            .takenOut(cymbalId)
            .orElseThrow(() ->
                new RuleViolationException(
                    "cymbal_not_taken_out", "This cymbal was not taken out of a drawer"));
    StorageDrawer drawer =
        drawers.findAll().stream()
            .filter(each -> compartmentIn(each, place.compartmentId()).isPresent())
            .findFirst()
            .orElseThrow();
    StorageCompartment compartment = compartmentIn(drawer, place.compartmentId()).orElseThrow();
    // Others may have left meanwhile, and then the place is further to the front.
    int index = Math.min(place.frontToBack(), compartment.frontToBack().size());
    put(
        cymbalId,
        drawer.id(),
        compartment.number(),
        index,
        expectedVersion,
        reason,
        Origin.TAKEN_OUT_BEFORE);
  }

  private void put(
      UUID cymbalId,
      UUID drawerId,
      int compartment,
      int frontToBack,
      long expectedVersion,
      String reason,
      Origin whenNotStored) {
    PhysicalFacts facts =
        Optional.ofNullable(cymbals.physicalFacts(List.of(cymbalId)).get(cymbalId))
            .orElseThrow(() -> new NotFoundException("cymbal_not_found", "Cymbal not found"));
    if (facts.cymbal().archived()) {
      throw new RuleViolationException(
          "cymbal_archived", "This cymbal is archived. Restore it before storing it");
    }
    StorageDrawer target = load(drawerId);
    target.requireVersion(expectedVersion);
    Instant now = clock.instant();
    Origin origin = leaveOtherPlace(cymbalId, target, now).map(Origin::from).orElse(whenNotStored);
    target
        .put(
            CymbalMeasurements.translate(facts),
            compartment,
            frontToBack,
            origin,
            reason,
            CymbalMeasurements.ofIds(cymbals, target.cymbals()),
            now)
        .ifPresent(movement -> {
          store(target);
          movements.add(movement);
        });
  }

  private Optional<Place> leaveOtherPlace(UUID cymbalId, StorageDrawer target, Instant now) {
    Optional<StorageDrawer> other =
        drawers.findByCymbal(cymbalId).filter(drawer -> !drawer.id().equals(target.id()));
    if (other.isPresent()) {
      Place place = other.get().handOver(cymbalId);
      store(other.get());
      return Optional.of(place);
    }
    Optional<StorageUnit> unit = units.findByCymbal(cymbalId);
    return unit.map(found -> {
      UUID stackId = found.stackOf(cymbalId).orElseThrow().id();
      found.takeOut(cymbalId, now);
      units.save(found, now);
      events.publishEventsOf(found);
      return Place.stack(stackId);
    });
  }

  /** Records that a cymbal is out for now. Its place is remembered. */
  public void confirmTakenOut(UUID cymbalId, long expectedVersion, String reason) {
    StorageDrawer drawer =
        drawers
            .findByCymbal(cymbalId)
            .orElseThrow(() ->
                new RuleViolationException("cymbal_not_stored", "This cymbal is not in a drawer"));
    drawer.requireVersion(expectedVersion);
    takeOut(drawer, cymbalId, Kind.TAKEN_OUT, null, reason);
  }

  /** Frees the place, if there is one, of a cymbal that is no longer in the collection. */
  public void release(UUID cymbalId) {
    drawers
        .findByCymbal(cymbalId)
        .ifPresent(drawer -> takeOut(drawer, cymbalId, Kind.LEFT_COLLECTION, null, null));
  }

  /** Frees the place, if there is one, of a cymbal that goes to a stack of another unit. */
  void leaveForStack(UUID cymbalId, UUID stackId) {
    drawers
        .findByCymbal(cymbalId)
        .ifPresent(drawer -> takeOut(drawer, cymbalId, Kind.MOVED, Place.stack(stackId), null));
  }

  private void takeOut(StorageDrawer drawer, UUID cymbalId, Kind kind, Place to, String reason) {
    var movement = drawer.takeOut(cymbalId, kind, to, reason, clock.instant());
    store(drawer);
    movements.add(movement);
  }

  private void store(StorageDrawer drawer) {
    drawers.save(drawer, clock.instant());
    events.publishEventsOf(drawer);
  }

  private static Optional<StorageCompartment> compartmentIn(StorageDrawer drawer, UUID id) {
    return drawer.compartments().stream().filter(each -> each.id().equals(id)).findFirst();
  }

  private StorageDrawer load(UUID id) {
    return drawers
        .findById(id)
        .orElseThrow(() -> new NotFoundException("drawer_not_found", "Drawer not found"));
  }
}
