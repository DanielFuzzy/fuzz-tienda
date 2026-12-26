package com.cymbalvault.storage.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cymbalvault.shared.domain.DomainException;
import com.cymbalvault.storage.api.CymbalRemovedFromCompartment;
import com.cymbalvault.storage.api.CymbalStoredInCompartment;
import com.cymbalvault.storage.domain.StorageDrawer.Origin;
import com.cymbalvault.storage.domain.StorageMovement.Kind;
import com.cymbalvault.storage.domain.StorageMovement.Place;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class StorageDrawerTest {

  private static final Instant NOW = Instant.parse("2026-12-25T10:00:00Z");

  private final DrawerFixture given = new DrawerFixture();
  private final StorageDrawer drawer = given.first;

  @Test
  void hasExactlyTheCompartmentsC1ToC8() {
    assertThat(drawer.compartments())
        .extracting(StorageCompartment::number)
        .containsExactly(1, 2, 3, 4, 5, 6, 7, 8);
    assertThat(drawer.compartments().stream().filter(StorageCompartment::isLeft))
        .extracting(StorageCompartment::number)
        .containsExactly(1, 2, 3, 4);
    assertThat(drawer.compartment(2).mirror()).isEqualTo(7);

    List<StorageCompartment> seven = drawer.compartments().subList(0, 7);
    List<StorageCompartment> nine = new ArrayList<>(drawer.compartments());
    nine.add(drawer.compartment(1));
    List<StorageCompartment> reversed = drawer.compartments().reversed();
    for (List<StorageCompartment> wrong : List.of(seven, nine, reversed)) {
      assertThatThrownBy(() -> new StorageDrawer(UUID.randomUUID(), 1, drawer.settings(), wrong, 0))
          .isInstanceOf(IllegalArgumentException.class);
    }
    assertCode("compartment_not_found", () -> drawer.compartment(9));
  }

  @Test
  void theIndexCountsFromTheFront() {
    CymbalFacts back = given.put(given.measured("18", 1500), drawer, 1, 0);
    CymbalFacts front = given.put(given.measured("14", 900), drawer, 1, 0);
    CymbalFacts middle = given.put(given.measured("16", 1100), drawer, 1, 1);
    assertThat(drawer.compartment(1).frontToBack())
        .containsExactly(front.id(), middle.id(), back.id());

    var reordered = put(front, 1, 2, Origin.NOT_STORED).orElseThrow();
    assertThat(reordered.kind()).isEqualTo(Kind.REORDERED);
    assertThat(drawer.compartment(1).frontToBack())
        .containsExactly(middle.id(), back.id(), front.id());
    assertCode("position_invalid", () -> put(front, 1, 3, Origin.NOT_STORED));
  }

  @Test
  void aCymbalStandsInOnePlaceAndEveryChangeIsRecordedOnce() {
    CymbalFacts crash = given.measured("18", 1500);
    assertThat(put(crash, 1, 0, Origin.NOT_STORED).orElseThrow().kind()).isEqualTo(Kind.PLACED);
    assertThat(put(crash, 1, 0, Origin.NOT_STORED)).isEmpty();
    StorageMovement moved = put(crash, 8, 0, Origin.NOT_STORED).orElseThrow();
    assertThat(moved.kind()).isEqualTo(Kind.MOVED);
    assertThat(moved.from()).isEqualTo(Place.compartment(drawer.compartment(1).id(), 0));
    assertThat(drawer.cymbals()).containsExactly(crash.id());

    StorageMovement out = drawer.takeOut(crash.id(), Kind.TAKEN_OUT, null, " a gig ", NOW);
    assertThat(out.from()).isEqualTo(moved.to());
    assertThat(out.reason()).isEqualTo("a gig");
    assertThat(drawer.cymbals()).isEmpty();
    assertThat(put(crash, 8, 0, Origin.TAKEN_OUT_BEFORE).orElseThrow().kind())
        .isEqualTo(Kind.RETURNED);
    assertThat(drawer.pullEvents())
        .extracting(Object::getClass)
        .containsExactly(
            CymbalStoredInCompartment.class,
            CymbalStoredInCompartment.class,
            CymbalRemovedFromCompartment.class,
            CymbalStoredInCompartment.class);
  }

  @Test
  void onlyMeasuredWeightsCountAgainstTheLimits() {
    drawer.change(new DrawerSettings(3000, false, null));
    given.put(given.measured("18", 1500), drawer, 1);
    given.put(given.estimated("18", 9000), drawer, 2);
    given.put(given.unweighed("18"), drawer, 3);

    Load load = drawer.load(given.facts);
    assertThat(load).isEqualTo(new Load(1500, 9000, 1, 1, 1));
    assertThat(load.cymbals()).isEqualTo(3);

    assertCode("drawer_too_heavy", () -> put(given.measured("18", 1501), 4, 0, Origin.NOT_STORED));
    put(given.measured("18", 1500), 4, 0, Origin.NOT_STORED);
  }

  @Test
  void limitsOfACompartmentAreUnknownUntilTheOwnerSetsThem() {
    for (int i = 0; i < 40; i++) {
      given.put(given.unweighed("24"), drawer, 4);
    }
    drawer.limit(5, new CompartmentLimits(2000, 2, new BigDecimal("16"), null));
    assertCode("cymbal_too_large", () -> put(given.unweighed("18"), 5, 0, Origin.NOT_STORED));
    given.put(given.measured("14", 1200), drawer, 5);
    assertCode(
        "compartment_too_heavy", () -> put(given.measured("14", 801), 5, 0, Origin.NOT_STORED));
    CymbalFacts second = given.put(given.measured("14", 800), drawer, 5);
    assertCode("compartment_full", () -> put(given.unweighed("10"), 5, 0, Origin.NOT_STORED));
    // Changing the order of a full column is always possible.
    put(second, 5, 0, Origin.NOT_STORED);
  }

  @Test
  void theColourComparesColumnsUntilThereIsALimit() {
    given.put(given.measured("18", 1000), drawer, 1);
    given.put(given.measured("18", 1000), drawer, 2);
    given.put(given.measured("18", 4000), drawer, 3);
    given.put(given.unweighed("18"), drawer, 4);
    drawer.limit(6, new CompartmentLimits(1000, null, null, null));
    given.put(given.measured("14", 900), drawer, 6);

    var levels = LoadLevel.of(drawer, given.facts);
    assertThat(levels)
        .extracting(LoadLevel.Assessment::level)
        .containsExactly(
            LoadLevel.LOW,
            LoadLevel.LOW,
            LoadLevel.HIGH,
            LoadLevel.UNKNOWN,
            LoadLevel.EMPTY,
            LoadLevel.HIGH,
            LoadLevel.EMPTY,
            LoadLevel.EMPTY);
    assertThat(levels.get(2).share()).isNull();
    assertThat(levels.get(2).basis()).isEqualTo(LoadLevel.Basis.COMPARISON);
    assertThat(levels.get(5).share()).isEqualTo(0.9);
    assertThat(levels.get(5).basis()).isEqualTo(LoadLevel.Basis.LIMIT);
  }

  @Test
  void theBalanceIsJudgedByCountWhileWeightsAreMissing() {
    given.put(given.measured("18", 3000), drawer, 1);
    given.put(given.measured("14", 1000), drawer, 8);
    assertThat(SideBalance.of(drawer, given.facts).state())
        .isEqualTo(SideBalance.State.LEFT_HEAVIER);
    given.put(given.unweighed("14"), drawer, 7);
    SideBalance balance = SideBalance.of(drawer, given.facts);
    assertThat(balance.byWeight()).isFalse();
    assertThat(balance.state()).isEqualTo(SideBalance.State.RIGHT_HEAVIER);
  }

  private Optional<StorageMovement> put(
      CymbalFacts cymbal, int compartment, int index, Origin origin) {
    return drawer.put(cymbal, compartment, index, origin, null, given.facts, NOW);
  }

  private static void assertCode(String code, Runnable action) {
    assertThatThrownBy(action::run)
        .isInstanceOfSatisfying(
            DomainException.class, exception -> assertThat(exception.code()).isEqualTo(code));
  }
}
