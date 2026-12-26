package com.cymbalvault.storage.application;

import com.cymbalvault.collection.api.CymbalDirectory;
import com.cymbalvault.collection.api.CymbalDirectory.CymbalReference;
import com.cymbalvault.collection.api.CymbalDirectory.PhysicalFacts;
import com.cymbalvault.shared.domain.NotFoundException;
import com.cymbalvault.shared.domain.RuleViolationException;
import com.cymbalvault.storage.application.PlacementHistory.Placement;
import com.cymbalvault.storage.domain.PlacementAdvisor;
import com.cymbalvault.storage.domain.PlacementAdvisor.Advice;
import com.cymbalvault.storage.domain.Stack;
import com.cymbalvault.storage.domain.StorageDrawerRepository;
import com.cymbalvault.storage.domain.StorageUnit;
import com.cymbalvault.storage.domain.StorageUnitRepository;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Read side of storage, including recommendations, which never change anything. */
@Service
@Transactional(readOnly = true)
public class StorageQueries implements StorageViews {

  private static final int MAX_SUGGESTIONS = 5;
  private static final int RECENT = 5;

  private final StorageUnitRepository units;
  private final StorageDrawerRepository drawers;
  private final PlacementHistory history;
  private final CymbalDirectory cymbals;

  StorageQueries(
      StorageUnitRepository units,
      StorageDrawerRepository drawers,
      PlacementHistory history,
      CymbalDirectory cymbals) {
    this.units = units;
    this.drawers = drawers;
    this.history = history;
    this.cymbals = cymbals;
  }

  public List<UnitView> units() {
    List<StorageUnit> all = units.findAll();
    Map<UUID, PhysicalFacts> facts = cymbals.physicalFacts(CymbalMeasurements.contents(all));
    return all.stream().map(unit -> view(unit, facts)).toList();
  }

  public CymbalStorageView storageOf(UUID cymbalId) {
    requireCymbal(cymbalId);
    LocationView location =
        units.findByCymbal(cymbalId).map(unit -> location(unit, cymbalId)).orElse(null);
    return new CymbalStorageView(
        location,
        history.of(cymbalId).stream()
            .map(p ->
                new PlacementView(
                    p.unitName(), p.stackName(), p.placedAt(), p.endedAt(), p.inDrawer()))
            .toList());
  }

  public AdviceView advise(UUID cymbalId) {
    PhysicalFacts cymbal = requireCymbal(cymbalId);
    if (cymbal.cymbal().archived()) {
      throw new RuleViolationException(
          "cymbal_archived", "This cymbal is archived. Restore it before storing it");
    }
    List<StorageUnit> all = units.findAll();
    Map<UUID, StorageUnit> byId =
        all.stream().collect(Collectors.toMap(StorageUnit::id, Function.identity()));
    Advice advice =
        PlacementAdvisor.advise(
            CymbalMeasurements.translate(cymbal), all, CymbalMeasurements.of(cymbals, all));
    return new AdviceView(
        advice.suggestions().stream()
            .limit(MAX_SUGGESTIONS)
            .map(suggestion -> {
              StorageUnit unit = byId.get(suggestion.unitId());
              Stack stack = unit.stack(suggestion.stackId());
              int others = stack.cymbals().size() - (stack.cymbals().contains(cymbalId) ? 1 : 0);
              return new SuggestionView(
                  unit.id(),
                  unit.details().name(),
                  stack.id(),
                  stack.settings().name(),
                  suggestion.position(),
                  others,
                  unit.version(),
                  suggestion.reasons());
            })
            .toList(),
        advice.rejections().stream()
            .map(rejection -> {
              StorageUnit unit = byId.get(rejection.unitId());
              return new RejectionView(
                  unit.details().name(),
                  unit.stack(rejection.stackId()).settings().name(),
                  rejection.obstacle().message());
            })
            .toList());
  }

  public StorageSummary summary() {
    List<StorageUnit> all = units.findAll();
    Set<UUID> stored = new HashSet<>(CymbalMeasurements.contents(all));
    drawers.findAll().forEach(drawer -> stored.addAll(drawer.cymbals()));
    int capacity =
        all.stream()
            .flatMap(unit -> unit.stacks().stream())
            .mapToInt(stack -> stack.settings().maxCymbals())
            .sum();
    List<Placement> latest = history.latest(RECENT);
    Map<UUID, CymbalReference> names =
        cymbals.findAll(latest.stream().map(Placement::cymbalId).distinct().toList());
    return new StorageSummary(
        stored.size(),
        capacity,
        cymbals.inCollection().stream().filter(cymbal -> !stored.contains(cymbal.id())).toList(),
        latest.stream()
            .map(p ->
                new RecentPlacementView(
                    names.get(p.cymbalId()), p.unitName(), p.stackName(), p.placedAt()))
            .toList());
  }

  private PhysicalFacts requireCymbal(UUID id) {
    PhysicalFacts facts = cymbals.physicalFacts(List.of(id)).get(id);
    if (facts == null) {
      throw new NotFoundException("cymbal_not_found", "Cymbal not found");
    }
    return facts;
  }

  private static LocationView location(StorageUnit unit, UUID cymbalId) {
    Stack stack = unit.stackOf(cymbalId).orElseThrow();
    return new LocationView(
        unit.id(),
        unit.details().name(),
        stack.id(),
        stack.settings().name(),
        stack.cymbals().indexOf(cymbalId),
        stack.cymbals().size());
  }

  private static UnitView view(StorageUnit unit, Map<UUID, PhysicalFacts> facts) {
    List<Integer> weights =
        unit.stacks().stream()
            .flatMap(stack -> stack.cymbals().stream())
            .map(id -> facts.get(id).weightGrams())
            .collect(Collectors.toList());
    return new UnitView(
        unit.id(),
        unit.details().name(),
        unit.details().kind(),
        unit.details().maxWeightGrams(),
        weights.stream().filter(Objects::nonNull).mapToInt(Integer::intValue).sum(),
        (int) weights.stream().filter(Objects::isNull).count(),
        unit.details().notes(),
        unit.version(),
        unit.stacks().stream().map(stack -> view(stack, facts)).toList());
  }

  private static StackView view(Stack stack, Map<UUID, PhysicalFacts> facts) {
    return new StackView(
        stack.id(),
        stack.settings().name(),
        stack.settings().maxCymbals(),
        stack.settings().maxDiameterInches(),
        stack.settings().allowedTypes().stream().sorted().toList(),
        stack.settings().notes(),
        stack.cymbals().stream()
            .map(facts::get)
            .map(cymbal ->
                new StoredCymbalView(
                    cymbal.cymbal().id(), cymbal.cymbal().displayName(), cymbal.diameterInches()))
            .toList());
  }
}
