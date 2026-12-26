package com.cymbalvault.storage.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.cymbalvault.storage.domain.DrawerAdvisor.Advice;
import com.cymbalvault.storage.domain.DrawerAdvisor.Option;
import com.cymbalvault.storage.domain.DrawerAdvisor.Rejection;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class DrawerAdvisorTest {

  private final DrawerFixture given = new DrawerFixture();

  @ParameterizedTest
  @CsvSource({"22, 1", "20, 1", "18, 1", "16, 2", "14, 3", "12, 3"})
  void everySizeHasItsZoneAndTiesGoToTheFirstDrawerAndColumn(String inches, int column) {
    Advice advice = advise(given.measured(inches, 1000));
    assertThat(advice.options()).hasSize(16);
    assertThat(advice.options().getFirst().drawerId()).isEqualTo(given.first.id());
    assertThat(advice.options().getFirst().compartment()).isEqualTo(column);
    assertThat(advice.options().getFirst().reasons())
        .contains("This zone suits a cymbal of " + inches + "″.", "The column is empty.");
  }

  @Test
  void aHeavyOuterColumnLosesToTheOneBesideIt() {
    for (StorageDrawer drawer : given.both) {
      for (int column : new int[] {1, 8}) {
        for (int i = 0; i < 5; i++) {
          given.put(given.measured("20", 2500), drawer, column);
        }
      }
    }
    assertThat(advise(given.measured("18", 1600)).options().getFirst().compartment()).isEqualTo(2);
  }

  @Test
  void smallCymbalsAreSpreadOverTheMiddleOfBothDrawers() {
    storeWhereAdvised(16, "14", 900);
    for (StorageDrawer drawer : given.both) {
      assertThat(counts(drawer)).containsExactly(0, 0, 2, 2, 2, 2, 0, 0);
    }
    // Once the middle is crowded, the columns beside it help out.
    storeWhereAdvised(16, "14", 900);
    for (StorageDrawer drawer : given.both) {
      assertThat(counts(drawer).get(1)).isPositive();
      assertThat(counts(drawer)).allMatch(count -> count <= 4);
    }
  }

  @Test
  void aMixedCollectionEndsUpBalanced() {
    for (int i = 0; i < 6; i++) {
      storeWhereAdvised(1, "20", 2400);
      storeWhereAdvised(1, "18", 1500);
      storeWhereAdvised(1, "16", 1100);
      storeWhereAdvised(1, "14", 850);
      storeWhereAdvised(1, "12", 500);
    }
    for (StorageDrawer drawer : given.both) {
      assertThat(SideBalance.of(drawer, given.facts).state()).isEqualTo(SideBalance.State.BALANCED);
    }
    double first = given.first.load(given.facts).measuredGrams();
    double second = given.second.load(given.facts).measuredGrams();
    assertThat(first / second).isBetween(0.75, 1.33);
  }

  @Test
  void theLighterSideAndTheEmptierDrawerArePreferred() {
    given.put(given.measured("18", 1500), given.first, 1);
    Option best = advise(given.measured("18", 1500)).options().getFirst();
    assertThat(best.drawerId()).isEqualTo(given.first.id());
    assertThat(best.compartment()).isEqualTo(8);
    assertThat(best.reasons()).contains("It is on the lighter side of the drawer.");

    given.put(given.measured("18", 1500), given.first, 8);
    best = advise(given.measured("18", 1500)).options().getFirst();
    assertThat(best.drawerId()).isEqualTo(given.second.id());
    assertThat(best.reasons()).contains("This drawer is used less than the other one.");
  }

  @Test
  void aMediumCymbalGoesWhereTheBalanceNeedsIt() {
    given.put(given.measured("18", 1500), given.first, 1);
    given.put(given.measured("18", 1500), given.second, 8);
    Option best = advise(given.measured("16", 1100)).options().getFirst();
    assertThat(best.drawerId()).isEqualTo(given.first.id());
    assertThat(best.compartment()).isBetween(6, 7);
  }

  @Test
  void showsTheLoadsBeforeAndAfterWithoutMixingMeasuredAndEstimated() {
    given.put(given.measured("14", 900), given.first, 3);
    given.put(given.unweighed("14"), given.first, 3);
    Option option = optionAt(advise(given.estimated("14", 800)), given.first, 3);

    assertThat(option.compartmentBefore()).isEqualTo(new Load(900, 0, 1, 0, 1));
    assertThat(option.compartmentAfter()).isEqualTo(new Load(900, 800, 1, 1, 1));
    assertThat(option.drawerAfter().cymbals()).isEqualTo(3);
  }

  @Test
  void smallCymbalsStandInFrontAndTheEffortToGetThereIsTold() {
    given.put(given.measured("14", 900), given.first, 1);
    given.put(given.measured("20", 2400), given.first, 1);

    Option large = optionAt(advise(given.measured("18", 1500)), given.first, 1);
    assertThat(large.frontToBack()).isEqualTo(1);
    assertThat(large.reasons())
        .contains("Move 1 cymbal aside first.", "Small cymbals stay in front of large ones.");
    Option small = optionAt(advise(given.measured("10", 300)), given.first, 1);
    assertThat(small.frontToBack()).isZero();
    assertThat(small.reasons()).contains("It goes in front, so nothing has to be moved.");
  }

  @Test
  void rejectsWhatDoesNotFitAndSaysWhenNothingDoes() {
    given.first.change(new DrawerSettings(1000, true, null));
    Advice advice = advise(given.measured("18", 1500));
    assertThat(advice.options()).hasSize(8);
    assertThat(advice.rejections())
        .hasSize(8)
        .extracting(rejection -> rejection.obstacle().code())
        .containsOnly("drawer_too_heavy");

    for (int column = 1; column <= 8; column++) {
      given.second.limit(column, new CompartmentLimits(null, null, new BigDecimal("16"), null));
    }
    advice = advise(given.measured("18", 1500));
    assertThat(advice.options()).isEmpty();
    assertThat(advice.rejections()).extracting(Rejection::compartment).hasSize(16);
    assertThat(advice.warnings())
        .contains(
            "No column can take this cymbal within the limits you set.",
            "The limit of drawer 2 is approximate and not verified.")
        .doesNotContain("The limit of drawer 1 is approximate and not verified.");
  }

  @Test
  void warnsAboutMissingWeights() {
    assertThat(advise(given.unweighed("18")).warnings())
        .contains(
            "The weight of this cymbal is unknown, so no weight limit can be checked for it.",
            "Because weights are missing, the balance is judged by the number of cymbals.");
    given.put(given.estimated("18", 1500), given.first, 1);
    assertThat(advise(given.estimated("18", 1500)).warnings())
        .contains(
            "The weight of this cymbal is not measured, so no weight limit can be checked for it.",
            "Cymbals in the drawers without a measured weight: 1."
                + " The real load is higher than the measured one.");
  }

  @Test
  void aCymbalInTheDrawerIsComparedAsIfItWereOutside() {
    CymbalFacts crash = given.put(given.measured("18", 1500), given.first, 4);
    Advice advice = advise(crash);
    assertThat(advice.options()).filteredOn(Option::current).hasSize(1);
    assertThat(optionAt(advice, given.first, 4).drawerBefore()).isEqualTo(Load.NONE);
    assertThat(advice.options().getFirst().compartment()).isEqualTo(1);
    assertThat(given.first.compartment(4).frontToBack()).containsExactly(crash.id());
  }

  @Test
  void theSameDrawersAlwaysGiveTheSameAdvice() {
    storeWhereAdvised(9, "16", 1100);
    CymbalFacts crash = given.measured("18", 1500);
    assertThat(advise(crash)).isEqualTo(advise(crash));
  }

  @Test
  void theWeightsCanBeChanged() {
    var onlyAccess = new AdvisorWeights(0, 0, 0, 0, 0, 0, 1);
    given.put(given.measured("10", 300), given.first, 1);
    Option best =
        DrawerAdvisor.advise(given.measured("20", 2400), given.both, given.facts, onlyAccess)
            .options()
            .getFirst();
    assertThat(best.compartment()).isEqualTo(2);
    assertThat(best.score().total()).isZero();
  }

  private void storeWhereAdvised(int count, String inches, int grams) {
    for (int i = 0; i < count; i++) {
      CymbalFacts cymbal = given.measured(inches, grams);
      Option best = advise(cymbal).options().getFirst();
      StorageDrawer drawer = best.drawerId().equals(given.first.id()) ? given.first : given.second;
      given.put(cymbal, drawer, best.compartment(), best.frontToBack());
    }
  }

  private Advice advise(CymbalFacts cymbal) {
    return DrawerAdvisor.advise(cymbal, given.both, given.facts, AdvisorWeights.DEFAULT);
  }

  private static Option optionAt(Advice advice, StorageDrawer drawer, int column) {
    return Stream.of(advice.options())
        .flatMap(List::stream)
        .filter(each -> each.drawerId().equals(drawer.id()) && each.compartment() == column)
        .findFirst()
        .orElseThrow();
  }

  private static List<Integer> counts(StorageDrawer drawer) {
    List<Integer> counts = new ArrayList<>();
    drawer.compartments().forEach(each -> counts.add(each.frontToBack().size()));
    return counts;
  }
}
