package com.cymbalvault.storage.application;

import com.cymbalvault.collection.api.CymbalDirectory;
import com.cymbalvault.shared.domain.NotFoundException;
import com.cymbalvault.shared.domain.RuleViolationException;
import com.cymbalvault.storage.api.StoragePlanning;
import com.cymbalvault.storage.domain.AdvisorWeights;
import com.cymbalvault.storage.domain.PlacementPlan;
import com.cymbalvault.storage.domain.PlacementPlan.Newcomer;
import com.cymbalvault.storage.domain.PlacementPlan.Situation;
import com.cymbalvault.storage.domain.PlacementPlanRepository;
import com.cymbalvault.storage.domain.PlannedCymbal;
import com.cymbalvault.storage.domain.StorageDrawer;
import com.cymbalvault.storage.domain.StorageDrawerRepository;
import java.time.Clock;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Stream;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Keeps the plans for batches of new cymbals. Only {@link #putAway} touches a drawer. */
@Service
@Transactional
public class PlanService implements StoragePlanning {

  private final PlacementPlanRepository plans;
  private final StorageDrawerRepository drawers;
  private final DrawerService drawerService;
  private final CymbalDirectory cymbals;
  private final AdvisorWeights weights;
  private final Clock clock;

  PlanService(
      PlacementPlanRepository plans,
      StorageDrawerRepository drawers,
      DrawerService drawerService,
      CymbalDirectory cymbals,
      AdvisorWeights weights,
      Clock clock) {
    this.plans = plans;
    this.drawers = drawers;
    this.drawerService = drawerService;
    this.cymbals = cymbals;
    this.weights = weights;
    this.clock = clock;
  }

  @Override
  public void update(UUID planId, List<PlannedArrival> batch, boolean complete) {
    Optional<PlacementPlan> existing = plans.findById(planId);
    // Without a plan the batch still goes on, and its cymbals get their places one by one.
    if (existing.isEmpty() ? batch.isEmpty() : existing.get().isCancelled()) {
      return;
    }
    PlacementPlan plan = existing.orElseGet(() -> PlacementPlan.start(planId, clock.instant()));
    if (existing.isEmpty()) {
      plans.add(plan);
    }
    List<Newcomer> newcomers =
        batch.stream()
            .map(each ->
                new Newcomer(
                    each.key(),
                    each.cymbalId(),
                    each.name(),
                    each.type(),
                    each.diameterInches(),
                    each.weightGrams(),
                    each.weightMeasured()))
            .toList();
    plan.update(
        newcomers,
        complete,
        situation(plan, batch.stream().map(PlannedArrival::cymbalId).filter(Objects::nonNull)));
    plans.save(plan);
  }

  @Override
  public void settle(UUID planId) {
    plans
        .findById(planId)
        .filter(plan -> !plan.isCancelled())
        .filter(plan -> plan.cymbals().stream().noneMatch(PlannedCymbal::isPlaced))
        .ifPresent(plan -> {
          plan.recalculate(situation(plan));
          plans.save(plan);
        });
  }

  @Override
  public void cancel(UUID planId) {
    plans
        .findById(planId)
        .ifPresent(plan -> {
          plan.cancel();
          plans.save(plan);
        });
  }

  /** Calculates the places of everybody who waits, except where the owner has chosen. */
  public void recalculate(UUID planId) {
    change(planId, plan -> plan.recalculate(situation(plan)));
  }

  public void choose(UUID planId, UUID key, UUID drawerId, int compartment, Integer frontToBack) {
    change(planId, plan -> plan.choose(key, drawerId, compartment, frontToBack, situation(plan)));
  }

  public void release(UUID planId, UUID key) {
    change(planId, plan -> plan.release(key, situation(plan)));
  }

  /**
   * Records that a cymbal physically stands in its planned place. The plan hears of it like of any
   * other placement, see {@link #placed}. Confirming it again changes nothing.
   */
  void putAway(UUID planId, UUID key) {
    PlacementPlan plan = load(planId);
    PlannedCymbal cymbal = plan.require(key);
    if (cymbal.isPlaced()) {
      return;
    }
    if (!cymbal.isRegistered()) {
      throw new RuleViolationException("not_registered", "Register this cymbal first");
    }
    if (plan.isCancelled() || cymbal.place() == null) {
      throw new RuleViolationException("no_planned_place", "This cymbal has no planned place");
    }
    List<StorageDrawer> now = drawers.findAll();
    StorageDrawer target =
        now.stream()
            .filter(each -> each.id().equals(cymbal.place().drawerId()))
            .findFirst()
            .orElseThrow();
    drawerService.confirmPlaced(
        cymbal.cymbalId(),
        target.id(),
        cymbal.place().compartment(),
        plan.indexNow(cymbal, now),
        target.version(),
        null);
  }

  /** A cymbal was stored, in its planned place or wherever the owner preferred. */
  public void placed(UUID cymbalId) {
    for (PlacementPlan plan : plans.findWaitingFor(cymbalId)) {
      plan.placed(cymbalId, clock.instant());
      plans.save(plan);
    }
  }

  /** A cymbal has left the collection. */
  public void forget(UUID cymbalId) {
    for (PlacementPlan plan : plans.findWaitingFor(cymbalId)) {
      plan.forget(cymbalId);
      plans.save(plan);
    }
  }

  private void change(UUID planId, Consumer<PlacementPlan> change) {
    PlacementPlan plan = load(planId);
    change.accept(plan);
    plans.save(plan);
  }

  private PlacementPlan load(UUID id) {
    return plans
        .findById(id)
        .orElseThrow(() -> new NotFoundException("plan_not_found", "Plan not found"));
  }

  private Situation situation(PlacementPlan plan) {
    return situation(plan, Stream.empty());
  }

  private Situation situation(PlacementPlan plan, Stream<UUID> justRegistered) {
    return situation(plan, justRegistered, drawers.findAll(), cymbals, weights);
  }

  static Situation situation(
      PlacementPlan plan,
      Stream<UUID> justRegistered,
      List<StorageDrawer> drawers,
      CymbalDirectory cymbals,
      AdvisorWeights weights) {
    List<UUID> known =
        Stream.of(
                drawers.stream().flatMap(drawer -> drawer.cymbals().stream()),
                plan.cymbals().stream().map(PlannedCymbal::cymbalId).filter(Objects::nonNull),
                justRegistered)
            .flatMap(each -> each)
            .distinct()
            .toList();
    return new Situation(drawers, CymbalMeasurements.ofIds(cymbals, known), weights);
  }
}
