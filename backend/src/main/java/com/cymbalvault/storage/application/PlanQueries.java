package com.cymbalvault.storage.application;

import com.cymbalvault.collection.api.CymbalDirectory;
import com.cymbalvault.shared.domain.NotFoundException;
import com.cymbalvault.storage.domain.AdvisorWeights;
import com.cymbalvault.storage.domain.CymbalFacts;
import com.cymbalvault.storage.domain.LoadLevel;
import com.cymbalvault.storage.domain.Outlook;
import com.cymbalvault.storage.domain.Outlook.Prospect;
import com.cymbalvault.storage.domain.PlacementPlan;
import com.cymbalvault.storage.domain.PlacementPlan.Situation;
import com.cymbalvault.storage.domain.PlacementPlanRepository;
import com.cymbalvault.storage.domain.PlannedCymbal;
import com.cymbalvault.storage.domain.PlannedPlace;
import com.cymbalvault.storage.domain.StorageDrawer;
import com.cymbalvault.storage.domain.StorageDrawerRepository;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Read side of the plans. Looking at one never changes it. */
@Service
@Transactional(readOnly = true)
public class PlanQueries implements PlanViews {

  private final PlacementPlanRepository plans;
  private final StorageDrawerRepository drawers;
  private final CymbalDirectory cymbals;
  private final AdvisorWeights weights;

  PlanQueries(
      PlacementPlanRepository plans,
      StorageDrawerRepository drawers,
      CymbalDirectory cymbals,
      AdvisorWeights weights) {
    this.plans = plans;
    this.drawers = drawers;
    this.cymbals = cymbals;
    this.weights = weights;
  }

  public List<OpenPlanView> unfinished() {
    return plans.findUnfinished().stream()
        .map(plan -> {
          int waiting = (int) plan.waiting().stream().filter(PlannedCymbal::isRegistered).count();
          return new OpenPlanView(
              plan.id(), plan.createdAt(), waiting, plan.cymbals().size() - plan.waiting().size());
        })
        .toList();
  }

  public PlanView view(UUID planId) {
    PlacementPlan plan =
        plans
            .findById(planId)
            .orElseThrow(() -> new NotFoundException("plan_not_found", "Plan not found"));
    List<StorageDrawer> now = drawers.findAll();
    Situation situation = PlanService.situation(plan, Stream.empty(), now, cymbals, weights);
    Outlook outlook = plan.outlook(situation);
    Map<UUID, Prospect> prospects =
        outlook.cymbals().stream()
            .collect(Collectors.toMap(each -> each.cymbal().key(), Function.identity()));
    return new PlanView(
        plan.id(),
        plan.status(),
        !plan.waiting().isEmpty() && plan.isOutdated(situation),
        plan.cymbals().stream()
            .map(each -> view(each, prospects.get(each.key()), plan, situation))
            .toList(),
        now.stream().map(drawer -> view(drawer, situation.facts(), outlook)).toList(),
        outlook.warnings());
  }

  private static PlannedCymbalView view(
      PlannedCymbal cymbal, Prospect prospect, PlacementPlan plan, Situation situation) {
    CymbalFacts facts = prospect == null ? null : prospect.facts();
    if (facts == null) {
      facts = situation.facts().get(cymbal.cymbalId());
    }
    return new PlannedCymbalView(
        cymbal.key(),
        cymbal.cymbalId(),
        cymbal.name(),
        cymbal.type(),
        cymbal.diameterInches(),
        facts == null ? cymbal.weightGrams() : facts.weightGrams(),
        facts == null ? cymbal.measured() : facts.measured(),
        cymbal.placedAt(),
        cymbal.place() == null ? null : place(cymbal, prospect, plan, situation.drawers()),
        cymbal.chosenByOwner(),
        prospect == null ? List.of() : prospect.reasons(),
        prospect == null ? List.of() : prospect.warnings(),
        prospect == null
            ? List.of()
            : prospect.alternatives().stream()
                .map(each ->
                    new AlternativeView(
                        each.drawerId(),
                        drawer(situation.drawers(), each.drawerId()).number(),
                        each.compartment()))
                .toList());
  }

  private static PlannedPlaceView place(
      PlannedCymbal cymbal, Prospect prospect, PlacementPlan plan, List<StorageDrawer> now) {
    PlannedPlace place = cymbal.place();
    StorageDrawer drawer = drawer(now, place.drawerId());
    return new PlannedPlaceView(
        drawer.id(),
        drawer.number(),
        place.compartment(),
        prospect == null ? null : prospect.frontToBack(),
        prospect == null ? 0 : prospect.companions(),
        plan.indexNow(cymbal, now),
        drawer.compartment(place.compartment()).frontToBack().size());
  }

  private static ProjectedDrawerView view(
      StorageDrawer now, Map<UUID, CymbalFacts> facts, Outlook outlook) {
    StorageDrawer planned = drawer(outlook.drawers(), now.id());
    var projected = planned.load(outlook.facts());
    return new ProjectedDrawerView(
        now.id(),
        now.number(),
        now.settings().limitGrams(),
        now.settings().limitVerified(),
        DrawerQueries.view(now.load(facts)),
        DrawerQueries.view(projected),
        LoadLevel.of(projected, now.settings()),
        now.compartments().stream()
            .map(column ->
                new ProjectedColumnView(
                    column.number(),
                    DrawerQueries.view(StorageDrawer.load(column, facts)),
                    DrawerQueries.view(
                        StorageDrawer.load(planned.compartment(column.number()), outlook.facts()))))
            .toList());
  }

  private static StorageDrawer drawer(List<StorageDrawer> all, UUID id) {
    return all.stream().filter(each -> each.id().equals(id)).findFirst().orElseThrow();
  }
}
