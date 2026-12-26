package com.cymbalvault.storage.application;

import com.cymbalvault.collection.api.CymbalDirectory;
import com.cymbalvault.collection.api.CymbalDirectory.CymbalReference;
import com.cymbalvault.collection.api.CymbalDirectory.PhysicalFacts;
import com.cymbalvault.shared.domain.NotFoundException;
import com.cymbalvault.shared.domain.RuleViolationException;
import com.cymbalvault.storage.application.MovementLog.Entry;
import com.cymbalvault.storage.application.MovementLog.NamedPlace;
import com.cymbalvault.storage.application.MovementLog.TakenOut;
import com.cymbalvault.storage.domain.AdvisorWeights;
import com.cymbalvault.storage.domain.CymbalFacts;
import com.cymbalvault.storage.domain.DrawerAdvisor;
import com.cymbalvault.storage.domain.DrawerAdvisor.Advice;
import com.cymbalvault.storage.domain.DrawerAdvisor.Option;
import com.cymbalvault.storage.domain.Load;
import com.cymbalvault.storage.domain.LoadLevel;
import com.cymbalvault.storage.domain.SideBalance;
import com.cymbalvault.storage.domain.StorageCompartment;
import com.cymbalvault.storage.domain.StorageDrawer;
import com.cymbalvault.storage.domain.StorageDrawerRepository;
import com.cymbalvault.storage.domain.StorageUnitRepository;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Read side of the drawers, including advice, which never changes anything. */
@Service
@Transactional(readOnly = true)
public class DrawerQueries implements DrawerViews {

  /** A smaller gain is not worth carrying cymbals around. */
  private static final double WORTH_A_MOVE = 1;

  private final StorageDrawerRepository drawers;
  private final StorageUnitRepository units;
  private final MovementLog movements;
  private final CymbalDirectory cymbals;
  private final AdvisorWeights weights;

  DrawerQueries(
      StorageDrawerRepository drawers,
      StorageUnitRepository units,
      MovementLog movements,
      CymbalDirectory cymbals,
      AdvisorWeights weights) {
    this.drawers = drawers;
    this.units = units;
    this.movements = movements;
    this.cymbals = cymbals;
    this.weights = weights;
  }

  public DrawersView drawers() {
    List<StorageDrawer> all = drawers.findAll();
    Map<UUID, PhysicalFacts> contents = cymbals.physicalFacts(contentsOf(all));
    Map<UUID, CymbalFacts> facts = CymbalMeasurements.translate(contents);

    List<CymbalReference> collection = cymbals.inCollection();
    Set<UUID> stored = new HashSet<>(contents.keySet());
    stored.addAll(CymbalMeasurements.contents(units.findAll()));
    List<TakenOutView> out = takenOut(movements.takenOut(), all, collection);
    out.forEach(each -> stored.add(each.cymbal().id()));
    return new DrawersView(
        collection.size(),
        view(all.stream().map(each -> each.load(facts)).reduce(Load.NONE, Load::plus)),
        all.stream().map(drawer -> view(drawer, contents, facts)).toList(),
        out,
        collection.stream().filter(cymbal -> !stored.contains(cymbal.id())).toList());
  }

  public CymbalInDrawersView of(UUID cymbalId) {
    CymbalReference cymbal = require(cymbalId).cymbal();
    List<StorageDrawer> all = drawers.findAll();
    List<TakenOut> out = movements.takenOut(cymbalId).map(List::of).orElse(List.of());
    return new CymbalInDrawersView(
        all.stream()
            .filter(drawer -> drawer.compartmentOf(cymbalId).isPresent())
            .findFirst()
            .map(drawer -> place(drawer, cymbalId))
            .orElse(null),
        takenOut(out, all, cymbal.archived() ? List.of() : List.of(cymbal)).stream()
            .findFirst()
            .orElse(null),
        named(movements.of(cymbalId)));
  }

  public List<MovementView> latestMovements(int count) {
    return named(movements.latest(count));
  }

  public DrawerAdviceView advise(UUID cymbalId) {
    PhysicalFacts cymbal = require(cymbalId);
    if (cymbal.cymbal().archived()) {
      throw new RuleViolationException(
          "cymbal_archived", "This cymbal is archived. Restore it before storing it");
    }
    List<StorageDrawer> all = drawers.findAll();
    Advice advice =
        DrawerAdvisor.advise(
            CymbalMeasurements.translate(cymbal),
            all,
            CymbalMeasurements.ofIds(cymbals, contentsOf(all)),
            weights);
    return new DrawerAdviceView(
        view(cymbal),
        advice.options().stream().map(option -> view(option, all)).toList(),
        advice.rejections().stream()
            .map(rejection ->
                new RejectedView(
                    drawer(all, rejection.drawerId()).number(),
                    rejection.compartment(),
                    rejection.obstacle().message()))
            .toList(),
        advice.warnings());
  }

  /** The single move that helps most, if any is worth it. A separate offer, never automatic. */
  public Optional<RebalanceView> rebalance() {
    List<StorageDrawer> all = drawers.findAll();
    Map<UUID, PhysicalFacts> contents = cymbals.physicalFacts(contentsOf(all));
    Map<UUID, CymbalFacts> facts = CymbalMeasurements.translate(contents);
    RebalanceView best = null;
    double bestGain = WORTH_A_MOVE;
    for (UUID cymbalId : contentsOf(all)) {
      List<Option> options =
          DrawerAdvisor.advise(facts.get(cymbalId), all, facts, weights).options();
      Option target = options.getFirst();
      Option now = options.stream().filter(Option::current).findFirst().orElseThrow();
      double gain = now.score().total() - target.score().total();
      if (gain > bestGain) {
        bestGain = gain;
        StorageDrawer from =
            all.stream()
                .filter(each -> each.compartmentOf(cymbalId).isPresent())
                .findFirst()
                .orElseThrow();
        best =
            new RebalanceView(
                view(contents.get(cymbalId)), place(from, cymbalId), view(target, all));
      }
    }
    return Optional.ofNullable(best);
  }

  private List<TakenOutView> takenOut(
      List<TakenOut> places, List<StorageDrawer> all, List<CymbalReference> inCollection) {
    Map<UUID, CymbalReference> names =
        inCollection.stream().collect(Collectors.toMap(CymbalReference::id, each -> each));
    List<TakenOutView> views = new ArrayList<>();
    for (TakenOut place : places) {
      CymbalReference cymbal = names.get(place.cymbalId());
      if (cymbal == null) {
        continue;
      }
      for (StorageDrawer drawer : all) {
        for (StorageCompartment compartment : drawer.compartments()) {
          if (compartment.id().equals(place.compartmentId())) {
            views.add(
                new TakenOutView(
                    cymbal,
                    drawer.id(),
                    drawer.number(),
                    compartment.number(),
                    Math.min(place.frontToBack(), compartment.frontToBack().size()),
                    drawer.version(),
                    place.reason(),
                    place.takenOutAt()));
          }
        }
      }
    }
    return views;
  }

  private DrawerPlaceView place(StorageDrawer drawer, UUID cymbalId) {
    StorageCompartment compartment = drawer.compartmentOf(cymbalId).orElseThrow();
    int index = compartment.frontToBack().indexOf(cymbalId);
    List<UUID> inFront = compartment.frontToBack().subList(0, index);
    Map<UUID, CymbalReference> names = cymbals.findAll(inFront);
    return new DrawerPlaceView(
        drawer.id(),
        drawer.number(),
        drawer.version(),
        compartment.number(),
        index,
        compartment.frontToBack().size(),
        inFront.stream().map(names::get).toList());
  }

  private List<MovementView> named(List<Entry> entries) {
    Map<UUID, CymbalReference> names =
        cymbals.findAll(entries.stream().map(Entry::cymbalId).distinct().toList());
    return entries.stream()
        .map(entry ->
            new MovementView(
                names.get(entry.cymbalId()),
                entry.kind(),
                view(entry.from()),
                view(entry.to()),
                entry.reason(),
                entry.occurredAt()))
        .toList();
  }

  private static DrawerView view(
      StorageDrawer drawer, Map<UUID, PhysicalFacts> contents, Map<UUID, CymbalFacts> facts) {
    Load load = drawer.load(facts);
    SideBalance balance = SideBalance.of(drawer, facts);
    List<LoadLevel.Assessment> levels = LoadLevel.of(drawer, facts);
    return new DrawerView(
        drawer.id(),
        drawer.number(),
        drawer.settings().limitGrams(),
        drawer.settings().limitVerified(),
        drawer.settings().notes(),
        drawer.version(),
        view(load),
        LoadLevel.of(load, drawer.settings()),
        new BalanceView(
            view(balance.left()), view(balance.right()), balance.state(), balance.byWeight()),
        drawer.compartments().stream()
            .map(compartment -> {
              LoadLevel.Assessment level = levels.get(compartment.number() - 1);
              return new CompartmentView(
                  compartment.id(),
                  compartment.number(),
                  compartment.limits(),
                  view(StorageDrawer.load(compartment, facts)),
                  level.level(),
                  level.basis(),
                  level.share(),
                  compartment.frontToBack().stream()
                      .map(contents::get)
                      .map(DrawerQueries::view)
                      .toList());
            })
            .toList());
  }

  private static OptionView view(Option option, List<StorageDrawer> all) {
    StorageDrawer drawer = drawer(all, option.drawerId());
    return new OptionView(
        drawer.id(),
        drawer.number(),
        drawer.version(),
        option.compartment(),
        option.frontToBack(),
        option.current(),
        view(option.drawerBefore()),
        view(option.drawerAfter()),
        view(option.compartmentBefore()),
        view(option.compartmentAfter()),
        option.score(),
        option.reasons());
  }

  private static StandingCymbalView view(PhysicalFacts facts) {
    return new StandingCymbalView(
        facts.cymbal().id(),
        facts.cymbal().displayName(),
        facts.type(),
        facts.diameterInches(),
        facts.weightGrams(),
        facts.weightMeasured());
  }

  private static LoadView view(Load load) {
    return new LoadView(
        load.cymbals(),
        load.measuredGrams(),
        load.estimatedGrams(),
        load.measured(),
        load.estimated(),
        load.unknown());
  }

  private static PlaceView view(NamedPlace place) {
    return place == null
        ? null
        : new PlaceView(place.unitName(), place.placeName(), place.frontToBack());
  }

  private static StorageDrawer drawer(List<StorageDrawer> all, UUID id) {
    return all.stream().filter(each -> each.id().equals(id)).findFirst().orElseThrow();
  }

  private static List<UUID> contentsOf(List<StorageDrawer> all) {
    return all.stream().flatMap(drawer -> drawer.cymbals().stream()).toList();
  }

  private PhysicalFacts require(UUID id) {
    PhysicalFacts facts = cymbals.physicalFacts(List.of(id)).get(id);
    if (facts == null) {
      throw new NotFoundException("cymbal_not_found", "Cymbal not found");
    }
    return facts;
  }
}
