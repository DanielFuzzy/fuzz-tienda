package com.cymbalvault.storage.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.cymbalvault.storage.domain.PlacementAdvisor.Advice;
import com.cymbalvault.storage.domain.PlacementAdvisor.Suggestion;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class PlacementAdvisorTest {

  private final Map<UUID, CymbalFacts> facts = new HashMap<>();
  private final StorageUnit unit =
      StorageUnit.create(new UnitDetails("Case", UnitKind.CASE, null, null));

  @Test
  void keepsLargerCymbalsBelowAndOffersTheTopAsAlternative() {
    UUID stack = stack("Main", 5, "22", "22", "18", "10");

    Advice advice = advise(cymbal("16"));

    assertThat(advice.suggestions()).extracting(Suggestion::position).containsExactly(2, 3);
    assertThat(advice.suggestions().getFirst().stackId()).isEqualTo(stack);
    assertThat(advice.suggestions().getFirst().reasons())
        .contains("Larger cymbals stay below smaller ones.", "Lift 1 cymbal first.");
    assertThat(advice.suggestions().getLast().reasons())
        .contains("It would lie on 1 smaller cymbal.", "Nothing needs lifting.");
  }

  @Test
  void equalSizeGoesOnTopOfItsPeers() {
    stack("Main", 5, "22", "18", "18");
    assertThat(advise(cymbal("18")).suggestions())
        .extracting(Suggestion::position)
        .containsExactly(2);
  }

  @Test
  void prefersLessDisruptionAndThenTheCloserFit() {
    stack("Deep", 9, "20", "14", "13", "12");
    UUID wide = stack("Wide", 9, "24");
    UUID snug = stack("Snug", 9, "18");

    List<Suggestion> suggestions = advise(cymbal("18")).suggestions();

    assertThat(suggestions.get(0).stackId()).isEqualTo(snug);
    assertThat(suggestions.get(1).stackId()).isEqualTo(wide);
  }

  @Test
  void explainsWhyNothingFits() {
    stack("Small", 3, "14");
    UUID full = stack("Full", 1, "22", "20");

    Advice advice = advise(cymbal("18"));

    assertThat(advice.suggestions()).isEmpty();
    assertThat(advice.rejections())
        .extracting(rejection -> rejection.obstacle().code())
        .containsExactly("cymbal_too_large", "stack_full");
    assertThat(advice.rejections().getLast().stackId()).isEqualTo(full);
  }

  @Test
  void doesNotSuggestThePlaceWhereItAlreadyLies() {
    UUID stack = stack("Main", 3, "22", "20", "10");
    CymbalFacts splash = facts.get(unit.stack(stack).cymbals().getLast());
    assertThat(advise(splash).suggestions()).isEmpty();
  }

  @Test
  void adviceChangesNothing() {
    UUID stack = stack("Main", 5, "22", "20");
    unit.pullEvents();
    advise(cymbal("18"));
    assertThat(unit.stack(stack).cymbals()).hasSize(1);
    assertThat(unit.pullEvents()).isEmpty();
  }

  private Advice advise(CymbalFacts cymbal) {
    return PlacementAdvisor.advise(cymbal, List.of(unit), facts);
  }

  private UUID stack(String name, int capacity, String limit, String... diameters) {
    UUID id = unit.addStack(new StackSettings(name, capacity, new BigDecimal(limit), null, null));
    for (int i = 0; i < diameters.length; i++) {
      unit.place(cymbal(diameters[i]), id, i, null, facts, Instant.EPOCH);
    }
    return id;
  }

  private CymbalFacts cymbal(String diameter) {
    CymbalFacts cymbal =
        new CymbalFacts(UUID.randomUUID(), "CRASH", new BigDecimal(diameter), null);
    facts.put(cymbal.id(), cymbal);
    return cymbal;
  }
}
