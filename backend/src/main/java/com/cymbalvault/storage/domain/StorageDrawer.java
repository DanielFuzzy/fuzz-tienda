package com.cymbalvault.storage.domain;

import com.cymbalvault.shared.domain.AggregateRoot;
import com.cymbalvault.shared.domain.ConflictException;
import com.cymbalvault.shared.domain.NotFoundException;
import com.cymbalvault.shared.domain.RuleViolationException;
import com.cymbalvault.storage.api.CymbalRemovedFromCompartment;
import com.cymbalvault.storage.api.CymbalStoredInCompartment;
import com.cymbalvault.storage.domain.StorageMovement.Kind;
import com.cymbalvault.storage.domain.StorageMovement.Place;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.UnaryOperator;

/**
 * One of the two flight cases of the owner. It always has exactly eight compartments; they are part
 * of the case and can neither be added nor removed.
 */
public final class StorageDrawer extends AggregateRoot {

  public static final int COMPARTMENTS = 8;

  private final UUID id;
  private final int number;
  private final long version;
  private final List<StorageCompartment> compartments;
  private DrawerSettings settings;

  public StorageDrawer(
      UUID id,
      int number,
      DrawerSettings settings,
      List<StorageCompartment> compartments,
      long version) {
    if (compartments.size() != COMPARTMENTS) {
      throw new IllegalArgumentException("A drawer has eight compartments");
    }
    for (int i = 0; i < COMPARTMENTS; i++) {
      if (compartments.get(i).number() != i + 1) {
        throw new IllegalArgumentException("The compartments must be C1 to C8, in this order");
      }
    }
    this.id = id;
    this.number = number;
    this.settings = settings;
    this.compartments = new ArrayList<>(compartments);
    this.version = version;
  }

  /** Rejects a command based on an outdated picture of this drawer. */
  public void requireVersion(long expected) {
    if (version != expected) {
      throw new ConflictException(
          "stale_version", "This drawer was changed in the meantime. Reload and try again");
    }
  }

  public void change(DrawerSettings newSettings) {
    settings = newSettings;
  }

  /** Also possible below the current contents, because the limit is then the truth to be shown. */
  public void limit(int compartment, CompartmentLimits limits) {
    replace(compartment, current -> current.with(limits));
  }

  /**
   * Stores a cymbal, or moves it within this drawer. The index counts from 0 at the front, among
   * the other cymbals of the compartment. The origin is its place outside this drawer, or null.
   *
   * @return empty if it already stands exactly there
   */
  public Optional<StorageMovement> put(
      CymbalFacts cymbal,
      int compartment,
      int frontToBack,
      Origin origin,
      String reason,
      Map<UUID, CymbalFacts> facts,
      Instant now) {
    Place from = placeOf(cymbal.id()).orElse(origin.place());
    StorageCompartment target = compartment(compartment);
    boolean stays = target.frontToBack().contains(cymbal.id());
    if (!stays) {
      obstacleTo(cymbal, compartment, facts)
          .ifPresent(obstacle -> {
            throw new RuleViolationException(obstacle.code(), obstacle.message());
          });
    }
    int others = target.frontToBack().size() - (stays ? 1 : 0);
    if (frontToBack < 0 || frontToBack > others) {
      throw new RuleViolationException(
          "position_invalid", "That position does not exist in the column");
    }
    Place to = Place.compartment(target.id(), frontToBack);
    if (to.equals(from)) {
      return Optional.empty();
    }
    compartments.replaceAll(each -> each.without(cymbal.id()));
    replace(compartment, current -> current.with(cymbal.id(), frontToBack));

    Kind kind = stays ? Kind.REORDERED : from != null ? Kind.MOVED : origin.arrival();
    raise(
        new CymbalStoredInCompartment(
            UUID.randomUUID(),
            now,
            cymbal.id(),
            from == null ? null : from.compartmentId(),
            target.id(),
            frontToBack));
    return Optional.of(StorageMovement.of(cymbal.id(), kind, from, to, reason, now));
  }

  /** Where a cymbal comes from, seen from the drawer that receives it. */
  public record Origin(Place place, Kind arrival) {
    public static final Origin NOT_STORED = new Origin(null, Kind.PLACED);
    public static final Origin TAKEN_OUT_BEFORE = new Origin(null, Kind.RETURNED);

    public static Origin from(Place place) {
      return new Origin(place, Kind.MOVED);
    }
  }

  /** Frees the place without an event, because the cymbal goes straight to another drawer. */
  public Place handOver(UUID cymbalId) {
    Place from =
        placeOf(cymbalId)
            .orElseThrow(() ->
                new RuleViolationException("cymbal_not_stored", "This cymbal is not in a drawer"));
    compartments.replaceAll(each -> each.without(cymbalId));
    return from;
  }

  /** The destination is null unless it goes to a stack of another storage unit. */
  public StorageMovement takeOut(UUID cymbalId, Kind kind, Place to, String reason, Instant now) {
    Place from = handOver(cymbalId);
    raise(new CymbalRemovedFromCompartment(UUID.randomUUID(), now, cymbalId, from.compartmentId()));
    return StorageMovement.of(cymbalId, kind, from, to, reason, now);
  }

  /** A copy to think with. What happens to it is never stored and raises no events. */
  StorageDrawer copy() {
    return new StorageDrawer(id, number, settings, compartments, version);
  }

  /** For a copy only: a cymbal that would stand there. */
  void imagine(UUID cymbalId, int compartment, int index) {
    replace(compartment, current -> current.with(cymbalId, index));
  }

  /** Checks only limits that are set, and only against weights that were measured. */
  public Optional<Obstacle> obstacleTo(
      CymbalFacts cymbal, int compartment, Map<UUID, CymbalFacts> facts) {
    return obstacleTo(cymbal, compartment, (StorageCompartment each) -> load(each, facts));
  }

  Optional<Obstacle> obstacleTo(
      CymbalFacts cymbal, int compartment, Function<StorageCompartment, Load> loads) {
    StorageCompartment target = compartment(compartment).without(cymbal.id());
    CompartmentLimits limits = target.limits();
    if (limits.maxDiameterInches() != null
        && cymbal.diameterInches().compareTo(limits.maxDiameterInches()) > 0) {
      return obstacle("cymbal_too_large", "The cymbal is too large for this column");
    }
    if (limits.maxCymbals() != null && target.frontToBack().size() >= limits.maxCymbals()) {
      return obstacle("compartment_full", "This column is full");
    }
    if (limits.maxWeightGrams() != null
        && exceeds(loads.apply(target).plus(cymbal), limits.maxWeightGrams())) {
      return obstacle("compartment_too_heavy", "The column would exceed its weight limit");
    }
    Load all = cymbal.measured() ? Load.of(List.of(cymbal)) : Load.NONE;
    for (StorageCompartment each : compartments) {
      all = all.plus(loads.apply(each.without(cymbal.id())));
    }
    if (exceeds(all, settings.limitGrams())) {
      return obstacle("drawer_too_heavy", "The drawer would exceed its weight limit");
    }
    return Optional.empty();
  }

  private static boolean exceeds(Load load, int limitGrams) {
    return load.measuredGrams() > limitGrams;
  }

  private static Optional<Obstacle> obstacle(String code, String message) {
    return Optional.of(new Obstacle(code, message));
  }

  public Load load(Map<UUID, CymbalFacts> facts) {
    return loadWithout(null, facts);
  }

  Load loadWithout(UUID cymbalId, Map<UUID, CymbalFacts> facts) {
    return compartments.stream()
        .map(each -> load(each.without(cymbalId), facts))
        .reduce(Load.NONE, Load::plus);
  }

  public static Load load(StorageCompartment compartment, Map<UUID, CymbalFacts> facts) {
    return Load.of(compartment.frontToBack().stream().map(facts::get).toList());
  }

  public Optional<StorageCompartment> compartmentOf(UUID cymbalId) {
    return compartments.stream().filter(each -> each.frontToBack().contains(cymbalId)).findFirst();
  }

  public Optional<Place> placeOf(UUID cymbalId) {
    return compartmentOf(cymbalId)
        .map(each -> Place.compartment(each.id(), each.frontToBack().indexOf(cymbalId)));
  }

  public StorageCompartment compartment(int wanted) {
    if (wanted < 1 || wanted > COMPARTMENTS) {
      throw new NotFoundException("compartment_not_found", "Column not found");
    }
    return compartments.get(wanted - 1);
  }

  private void replace(int compartment, UnaryOperator<StorageCompartment> change) {
    compartments.set(compartment - 1, change.apply(compartment(compartment)));
  }

  public UUID id() {
    return id;
  }

  public int number() {
    return number;
  }

  public DrawerSettings settings() {
    return settings;
  }

  /** C1 to C8. */
  public List<StorageCompartment> compartments() {
    return List.copyOf(compartments);
  }

  public List<UUID> cymbals() {
    return compartments.stream().flatMap(each -> each.frontToBack().stream()).toList();
  }

  public long version() {
    return version;
  }
}
