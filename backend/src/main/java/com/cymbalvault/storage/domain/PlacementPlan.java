package com.cymbalvault.storage.domain;

import com.cymbalvault.shared.domain.ConflictException;
import com.cymbalvault.shared.domain.NotFoundException;
import com.cymbalvault.shared.domain.RuleViolationException;
import com.cymbalvault.storage.domain.BatchPlanner.Candidate;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * Where the cymbals of one batch should stand. It is only a proposal: the drawers know nothing of
 * it, and a cymbal counts for their load once the owner has confirmed that it stands there.
 */
public final class PlacementPlan {

  public enum Status {
    /** Some cymbals of the batch are not described yet. */
    DRAFT,
    /** Everything is described. Registering has not finished. */
    READY,
    /** Every cymbal is registered, and none is confirmed to stand in its place. */
    AWAITING_PHYSICAL_PLACEMENT,
    PARTIALLY_CONFIRMED,
    COMPLETED,
    CANCELLED
  }

  /** The cymbal id is null until it is registered. */
  public record Newcomer(
      UUID key,
      UUID cymbalId,
      String name,
      String type,
      BigDecimal diameterInches,
      Integer weightGrams,
      boolean measured) {}

  /** What a plan is made for: the drawers, and what stands in them or is registered already. */
  public record Situation(
      List<StorageDrawer> drawers, Map<UUID, CymbalFacts> facts, AdvisorWeights weights) {}

  private final UUID id;
  private final Instant createdAt;
  private final long version;

  private boolean complete;
  private boolean cancelled;
  private String madeFor;
  private List<PlannedCymbal> cymbals;

  /** For the repository. New plans come from {@link #start}. */
  public PlacementPlan(
      UUID id,
      Instant createdAt,
      boolean complete,
      boolean cancelled,
      String madeFor,
      List<PlannedCymbal> cymbals,
      long version) {
    this.id = id;
    this.createdAt = createdAt;
    this.complete = complete;
    this.cancelled = cancelled;
    this.madeFor = madeFor;
    this.cymbals = List.copyOf(cymbals);
    this.version = version;
  }

  public static PlacementPlan start(UUID id, Instant now) {
    return new PlacementPlan(id, now, false, false, "", List.of(), 0);
  }

  /**
   * Takes over what is known about the batch now. Places are only calculated again when something
   * about the remaining cymbals or the drawers has changed. Whoever is registered keeps the place.
   *
   * @param everybody whether the whole batch is described
   */
  public void update(List<Newcomer> batch, boolean everybody, Situation situation) {
    requireActive();
    Map<UUID, PlannedCymbal> before = new HashMap<>();
    cymbals.forEach(each -> before.put(each.key(), each));
    List<PlannedCymbal> now = new ArrayList<>();
    for (Newcomer each : batch) {
      PlannedCymbal known = before.remove(each.key());
      if (known == null && each.cymbalId() != null) {
        // It has left the plan, for example because it was archived.
        continue;
      }
      if (known != null && known.isRegistered()) {
        now.add(known);
        continue;
      }
      now.add(
          new PlannedCymbal(
              each.key(),
              each.cymbalId(),
              each.name(),
              each.type(),
              each.diameterInches(),
              each.weightGrams(),
              each.measured(),
              known == null ? null : known.place(),
              known != null && known.chosenByOwner(),
              null));
    }
    before.values().stream().filter(PlannedCymbal::isRegistered).forEach(now::add);
    complete = everybody;
    cymbals = List.copyOf(now);
    for (PlannedCymbal each : now) {
      if (each.isRegistered()) {
        rename(each.key(), each.cymbalId());
      }
    }
    if (isOutdated(situation)) {
      calculate(situation, PlannedCymbal::isRegistered);
    }
  }

  /** Calculates everything again, except what the owner has chosen or put away. */
  public void recalculate(Situation situation) {
    requireActive();
    calculate(situation, _ -> false);
  }

  private void calculate(Situation situation, Predicate<PlannedCymbal> keeps) {
    List<Candidate> batch =
        waiting().stream()
            .map(each ->
                new Candidate(
                    factsOf(each, situation),
                    each.chosenByOwner() || keeps.test(each) ? each.place() : null))
            .toList();
    settle(BatchPlanner.plan(batch, situation.drawers(), situation.facts(), situation.weights()));
    madeFor = fingerprint(situation);
  }

  private void settle(Projection planned) {
    cymbals =
        cymbals.stream()
            .map(each -> {
              if (each.isPlaced()) {
                return each;
              }
              PlannedPlace place = planned.placeOf(each.standsAs());
              boolean stays = place != null && place.isSameCompartment(each.place());
              return each.at(place, each.chosenByOwner() && stays);
            })
            .toList();
  }

  /**
   * The owner prefers another place. Every other cymbal keeps its own.
   *
   * @param frontToBack counts from 0 at the front among the others that stand there or are planned
   *     there, or null for the best position
   */
  public void choose(
      UUID key, UUID drawerId, int compartment, Integer frontToBack, Situation situation) {
    requireActive();
    PlannedCymbal chosen = requireWaiting(key);
    Projection others = project(situation, each -> !each.key().equals(key));
    CymbalFacts facts = factsOf(chosen, situation);
    StorageDrawer drawer =
        others.drawers().stream()
            .filter(each -> each.id().equals(drawerId))
            .findFirst()
            .orElseThrow(() -> new NotFoundException("drawer_not_found", "Drawer not found"));
    int size = drawer.compartment(compartment).frontToBack().size();
    if (frontToBack != null && (frontToBack < 0 || frontToBack > size)) {
      throw new RuleViolationException(
          "position_invalid", "That position does not exist in the column");
    }
    Optional<Obstacle> obstacle =
        frontToBack == null
            ? others.put(facts, drawer, compartment)
            : others.put(facts, drawer, compartment, frontToBack);
    obstacle.ifPresent(found -> {
      throw new RuleViolationException(found.code(), found.message());
    });
    PlannedPlace place = others.placeOf(chosen.standsAs());
    cymbals =
        cymbals.stream()
            .map(each -> {
              if (each.isPlaced()) {
                return each;
              }
              return each.key().equals(key)
                  ? each.at(place, true)
                  : each.at(
                      Optional.ofNullable(others.placeOf(each.standsAs())).orElse(each.place()),
                      each.chosenByOwner());
            })
            .toList();
  }

  /** The owner lets the app decide about this cymbal again. */
  public void release(UUID key, Situation situation) {
    requireActive();
    PlannedCymbal released = requireWaiting(key);
    cymbals =
        cymbals.stream()
            .map(each -> each == released ? each.at(each.place(), false) : each)
            .toList();
    calculate(situation, each -> !each.key().equals(key));
  }

  /** The cymbal stands somewhere now, in its place or wherever the owner preferred. */
  public void placed(UUID cymbalId, Instant now) {
    cymbals =
        cymbals.stream()
            .map(each ->
                cymbalId.equals(each.cymbalId()) && !each.isPlaced() ? each.placed(now) : each)
            .toList();
  }

  /** The cymbal has left the collection, so nobody has to put it away any more. */
  public void forget(UUID cymbalId) {
    cymbals = cymbals.stream().filter(each -> !cymbalId.equals(each.cymbalId())).toList();
  }

  public void cancel() {
    cancelled = true;
  }

  /** The position among the cymbals that really stand in the column at this moment. */
  public int indexNow(PlannedCymbal cymbal, List<StorageDrawer> drawers) {
    return cymbal.place().indexIn(columnOf(cymbal.place(), drawers));
  }

  static StorageCompartment columnOf(PlannedPlace place, List<StorageDrawer> drawers) {
    return drawers.stream()
        .filter(each -> each.id().equals(place.drawerId()))
        .findFirst()
        .orElseThrow()
        .compartment(place.compartment());
  }

  /** Whether the places were calculated for something that is no longer true. */
  public boolean isOutdated(Situation situation) {
    return !madeFor.equals(fingerprint(situation));
  }

  public Outlook outlook(Situation situation) {
    return Outlook.of(this, situation);
  }

  /** The drawers with the planned cymbals in them, as far as the limits allow it. */
  Projection project(Situation situation, Predicate<PlannedCymbal> included) {
    Projection result = new Projection(situation.drawers(), situation.facts());
    for (PlannedCymbal each : waiting()) {
      if (each.place() != null && included.test(each)) {
        result.put(factsOf(each, situation), each.place());
      }
    }
    return result;
  }

  /** A registered cymbal may have been weighed since the plan was made. */
  static CymbalFacts factsOf(PlannedCymbal cymbal, Situation situation) {
    return cymbal.isRegistered()
        ? situation.facts().getOrDefault(cymbal.cymbalId(), cymbal.facts())
        : cymbal.facts();
  }

  /** Everything a calculation depends on, except what the plan itself brings into the drawers. */
  private String fingerprint(Situation situation) {
    Map<UUID, PlannedPlace> own = new HashMap<>();
    StringBuilder all = new StringBuilder(situation.weights().toString());
    for (PlannedCymbal each : cymbals) {
      if (each.place() != null) {
        own.put(each.standsAs(), each.place());
      }
      describe(all.append(each.key()), factsOf(each, situation));
    }
    for (StorageDrawer drawer : situation.drawers()) {
      all.append('\n').append(drawer.id()).append(drawer.settings().limitGrams());
      for (StorageCompartment compartment : drawer.compartments()) {
        CompartmentLimits limits = compartment.limits();
        all.append('\n')
            .append(limits.maxWeightGrams())
            .append(' ')
            .append(limits.maxCymbals())
            .append(' ')
            .append(limits.maxDiameterInches());
        // Whoever was put into another column than planned counts like any other cymbal there.
        compartment.frontToBack().stream()
            .filter(each -> !isAsPlanned(own.get(each), drawer, compartment))
            .forEach(each -> describe(all.append(each), situation.facts().get(each)));
      }
    }
    try {
      byte[] hash =
          MessageDigest.getInstance("SHA-256")
              .digest(all.toString().getBytes(StandardCharsets.UTF_8));
      return HexFormat.of().formatHex(hash);
    } catch (NoSuchAlgorithmException exception) {
      throw new IllegalStateException(exception);
    }
  }

  private static boolean isAsPlanned(
      PlannedPlace planned, StorageDrawer drawer, StorageCompartment compartment) {
    return planned != null
        && planned.drawerId().equals(drawer.id())
        && planned.compartment() == compartment.number();
  }

  private static void describe(StringBuilder text, CymbalFacts facts) {
    text.append(' ')
        .append(facts.diameterInches().stripTrailingZeros().toPlainString())
        .append(' ')
        .append(facts.weightGrams())
        .append(' ')
        .append(facts.measured())
        .append(';');
  }

  private void rename(UUID from, UUID to) {
    cymbals =
        cymbals.stream()
            .map(each ->
                each.place() == null
                    ? each
                    : each.at(each.place().renamed(from, to), each.chosenByOwner()))
            .toList();
  }

  private void requireActive() {
    if (cancelled) {
      throw new ConflictException("plan_cancelled", "This plan was cancelled");
    }
  }

  private PlannedCymbal requireWaiting(UUID key) {
    PlannedCymbal cymbal = require(key);
    if (cymbal.isPlaced()) {
      throw new ConflictException("cymbal_put_away", "This cymbal has already been put away");
    }
    return cymbal;
  }

  public PlannedCymbal require(UUID key) {
    return cymbals.stream()
        .filter(each -> each.key().equals(key))
        .findFirst()
        .orElseThrow(() -> new NotFoundException("plan_cymbal_not_found", "Cymbal not found"));
  }

  /** Those that are not put away yet. */
  public List<PlannedCymbal> waiting() {
    return cymbals.stream().filter(each -> !each.isPlaced()).toList();
  }

  public Status status() {
    if (cancelled) {
      return Status.CANCELLED;
    }
    if (!complete || cymbals.isEmpty()) {
      return Status.DRAFT;
    }
    if (!cymbals.stream().allMatch(PlannedCymbal::isRegistered)) {
      return Status.READY;
    }
    long placed = cymbals.stream().filter(PlannedCymbal::isPlaced).count();
    return placed == 0
        ? Status.AWAITING_PHYSICAL_PLACEMENT
        : placed < cymbals.size() ? Status.PARTIALLY_CONFIRMED : Status.COMPLETED;
  }

  public UUID id() {
    return id;
  }

  public Instant createdAt() {
    return createdAt;
  }

  public boolean isComplete() {
    return complete;
  }

  public boolean isCancelled() {
    return cancelled;
  }

  /** Identifies what the places were calculated for. */
  public String madeFor() {
    return madeFor;
  }

  public List<PlannedCymbal> cymbals() {
    return cymbals;
  }

  public long version() {
    return version;
  }
}
