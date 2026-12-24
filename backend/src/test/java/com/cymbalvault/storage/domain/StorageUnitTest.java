package com.cymbalvault.storage.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cymbalvault.shared.domain.DomainException;
import com.cymbalvault.storage.api.CymbalMoved;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class StorageUnitTest {

  private static final Instant NOW = Instant.parse("2026-03-10T20:00:00Z");

  private final Map<UUID, CymbalFacts> facts = new HashMap<>();
  private final StorageUnit unit =
      StorageUnit.create(new UnitDetails("Case", UnitKind.CASE, 5000, null));
  private final UUID stack = unit.addStack(settings("Main", 3, "20"));

  @Test
  void keepsTheOrderFromBottomToTop() {
    CymbalFacts ride = put(cymbal("20", 2000), 0);
    CymbalFacts splash = put(cymbal("10", 300), 1);
    CymbalFacts crash = put(cymbal("18", 1500), 1);
    assertThat(order()).containsExactly(ride.id(), crash.id(), splash.id());

    put(ride, 2);
    assertThat(order()).containsExactly(crash.id(), splash.id(), ride.id());
  }

  @Test
  void movingWithinAFullStackIsAllowedButAddingIsNot() {
    CymbalFacts bottom = put(cymbal("18", null), 0);
    put(cymbal("18", null), 1);
    put(cymbal("18", null), 2);

    put(bottom, 2);
    assertCode("stack_full", () -> put(cymbal("10", null), 0));
  }

  @Test
  void limitsAreEnforced() {
    UUID hats = unit.addStack(new StackSettings("Hats", 4, null, Set.of("HI_HAT"), null));
    assertCode("cymbal_too_large", () -> put(cymbal("20.5", null), 0));
    assertCode(
        "cymbal_type_not_allowed", () -> unit.place(cymbal("14", null), hats, 0, null, facts, NOW));

    put(cymbal("20", 3000), 0);
    assertCode("unit_too_heavy", () -> put(cymbal("18", 2001), 1));
    put(cymbal("18", 2000), 1);
    assertCode("position_invalid", () -> put(cymbal("10", null), 3));
  }

  @Test
  void everyMoveRaisesOneEventAndStayingRaisesNone() {
    UUID other = unit.addStack(settings("Other", 3, null));
    CymbalFacts crash = put(cymbal("18", null), 0);
    put(crash, 0);
    unit.place(crash, other, 0, null, facts, NOW);
    unit.takeOut(crash.id(), NOW);

    assertThat(unit.pullEvents())
        .extracting(event -> ((CymbalMoved) event).fromStackId())
        .containsExactly(null, stack, other);
    assertThat(unit.stackOf(crash.id())).isEmpty();
  }

  @Test
  void limitsCannotShrinkBelowTheContents() {
    put(cymbal("18", 1500), 0);
    put(cymbal("16", 1000), 1);

    assertCode(
        "stack_contents_do_not_fit",
        () -> unit.changeStack(stack, settings("Main", 1, "20"), facts));
    assertCode(
        "stack_contents_do_not_fit",
        () -> unit.changeStack(stack, settings("Main", 3, "17"), facts));
    assertCode(
        "weight_limit_exceeded",
        () -> unit.change(new UnitDetails("Case", UnitKind.CASE, 2000, null), facts));
    assertCode("stack_not_empty", () -> unit.removeStack(stack));
    assertCode("unit_not_empty", unit::requireEmpty);
  }

  @Test
  void stackNamesAreUniqueInAUnit() {
    assertCode("stack_exists", () -> unit.addStack(settings("MAIN", 1, null)));
  }

  private List<UUID> order() {
    return unit.stack(stack).cymbals();
  }

  private CymbalFacts put(CymbalFacts cymbal, int position) {
    unit.place(cymbal, stack, position, null, facts, NOW);
    return cymbal;
  }

  private CymbalFacts cymbal(String diameter, Integer weight) {
    CymbalFacts cymbal =
        new CymbalFacts(UUID.randomUUID(), "CRASH", new BigDecimal(diameter), weight);
    facts.put(cymbal.id(), cymbal);
    return cymbal;
  }

  private static StackSettings settings(String name, int capacity, String diameter) {
    return new StackSettings(
        name, capacity, diameter == null ? null : new BigDecimal(diameter), null, null);
  }

  private static void assertCode(String code, Runnable action) {
    assertThatThrownBy(action::run)
        .isInstanceOfSatisfying(
            DomainException.class, exception -> assertThat(exception.code()).isEqualTo(code));
  }
}
