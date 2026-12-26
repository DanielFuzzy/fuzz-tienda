package com.cymbalvault.storage.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cymbalvault.shared.domain.ConflictException;
import com.cymbalvault.shared.domain.RuleViolationException;
import com.cymbalvault.storage.domain.PlacementPlan.Newcomer;
import com.cymbalvault.storage.domain.PlacementPlan.Situation;
import com.cymbalvault.storage.domain.PlacementPlan.Status;
import com.cymbalvault.storage.domain.StorageDrawer.Origin;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class PlacementPlanTest {

  private final DrawerFixture fixture = new DrawerFixture();
  private final PlacementPlan plan = PlacementPlan.start(UUID.randomUUID(), Instant.EPOCH);

  @Test
  void sevenCymbalsAreSpreadTogether() {
    List<Newcomer> batch =
        List.of(
            measured("20", 2500),
            measured("20", 2400),
            measured("18", 1600),
            measured("18", 1500),
            measured("14", 900),
            measured("14", 1100),
            measured("10", 300));
    plan.update(batch, true, situation());

    assertThat(plan.status()).isEqualTo(Status.READY);
    // There is a free column for each, so nobody has to share, and nothing entered a drawer.
    assertThat(plan.cymbals().stream().map(PlacementPlanTest::column)).doesNotHaveDuplicates();
    assertThat(fixture.first.cymbals()).isEmpty();
    assertThat(fixture.second.cymbals()).isEmpty();
    assertThat(List.of(1, 8))
        .contains(place(batch.get(0)).compartment(), place(batch.get(1)).compartment());
    assertThat(place(batch.get(6)).compartment()).isBetween(3, 6);

    Outlook outlook = plan.outlook(situation());
    assertThat(outlook.drawers()).extracting(each -> each.cymbals().size()).contains(3, 4);
    assertThat(outlook.cymbals().getFirst().reasons())
        .contains("An outer column, because it measures 20″.", "It has the column to itself.");
    for (StorageDrawer drawer : outlook.drawers()) {
      assertThat(SideBalance.of(drawer, outlook.facts()).state())
          .isEqualTo(SideBalance.State.BALANCED);
    }
  }

  @Test
  void oneCymbalGetsTheAdviceOfTheAdvisor() {
    fixture.put(fixture.measured("20", 2500), fixture.first, 1);
    fixture.put(fixture.measured("14", 900), fixture.first, 4);
    fixture.put(fixture.measured("18", 1500), fixture.second, 8);
    for (String inches : List.of("8", "14", "16", "18", "20", "22")) {
      CymbalFacts cymbal = new CymbalFacts(UUID.randomUUID(), "CRASH", inches(inches), 1200, true);
      var advice =
          DrawerAdvisor.advise(cymbal, fixture.both, fixture.facts, AdvisorWeights.DEFAULT)
              .options()
              .getFirst();
      PlacementPlan alone = PlacementPlan.start(UUID.randomUUID(), Instant.EPOCH);
      alone.update(List.of(newcomer(inches, 1200, true)), true, situation());
      PlannedPlace place = alone.cymbals().getFirst().place();
      assertThat(place.drawerId()).isEqualTo(advice.drawerId());
      assertThat(place.compartment()).isEqualTo(advice.compartment());
      assertThat(place.inFront()).hasSize(advice.frontToBack());
    }
  }

  @Test
  void theSameSituationGivesTheSamePlan() {
    fill(40);
    List<Newcomer> batch = mixed(9);
    plan.update(batch, true, situation());
    PlacementPlan again = PlacementPlan.start(UUID.randomUUID(), Instant.EPOCH);
    again.update(batch, true, situation());
    assertThat(again.cymbals()).isEqualTo(plan.cymbals());
    again.recalculate(situation());
    assertThat(again.cymbals()).isEqualTo(plan.cymbals());
  }

  @Test
  void theWholeBatchCostsNoMoreThanOneAfterTheOther() {
    fill(30);
    List<Newcomer> batch = mixed(10);
    plan.update(batch, true, situation());

    Projection inTurn = new Projection(fixture.both, fixture.facts);
    for (Newcomer each : batch) {
      CymbalFacts cymbal = facts(each);
      var best =
          DrawerAdvisor.advise(cymbal, inTurn.drawers(), inTurn.facts(), AdvisorWeights.DEFAULT)
              .options()
              .getFirst();
      inTurn.put(cymbal, inTurn.drawer(best.drawerId()), best.compartment());
    }
    assertThat(cost(plan.project(situation(), _ -> true), batch))
        .isLessThanOrEqualTo(cost(inTurn, batch) + 1e-6);
  }

  @Test
  void theLastFreePlaceGoesToWhoeverHasNoOther() {
    // Only one column takes a 22″ at all, and it has room for one.
    limitAll(new CompartmentLimits(null, 1, inches("16"), null));
    fixture.second.limit(5, new CompartmentLimits(null, 1, inches("24"), null));
    Newcomer small = measured("14", 900);
    Newcomer large = measured("22", 3000);
    plan.update(List.of(small, large), true, situation());
    assertThat(place(large).drawerId()).isEqualTo(fixture.second.id());
    assertThat(place(large).compartment()).isEqualTo(5);
    assertThat(column(plan.require(small.key()))).isNotEqualTo(column(plan.require(large.key())));
  }

  @Test
  void limitsHoldForAllOfThemTogether() {
    limitAll(new CompartmentLimits(2000, null, null, null));
    List<Newcomer> batch = new ArrayList<>();
    for (int i = 0; i < 20; i++) {
      batch.add(measured("20", 1100));
    }
    plan.update(batch, true, situation());
    // Two of them are too heavy for a column, and there are sixteen columns.
    assertThat(plan.cymbals().stream().filter(each -> each.place() != null)).hasSize(16);
    Outlook outlook = plan.outlook(situation());
    assertThat(outlook.cymbals().stream().filter(each -> each.frontToBack() == null))
        .hasSize(4)
        .allSatisfy(each ->
            assertThat(each.warnings())
                .contains("No column can take this cymbal within the limits you set."));
  }

  @Test
  void standingCymbalsStayAndKeepTheirOrder() {
    CymbalFacts front = fixture.put(fixture.measured("14", 900), fixture.first, 3);
    CymbalFacts back = fixture.put(fixture.measured("18", 1500), fixture.first, 3);
    limitAll(new CompartmentLimits(null, 1, null, null));
    fixture.first.limit(3, CompartmentLimits.UNKNOWN);
    List<Newcomer> batch = new ArrayList<>();
    for (int i = 0; i < 17; i++) {
      batch.add(measured("16", 1200));
    }
    plan.update(batch, true, situation());
    assertThat(fixture.first.compartment(3).frontToBack()).containsExactly(front.id(), back.id());
    List<UUID> planned =
        plan.outlook(situation()).drawers().getFirst().compartment(3).frontToBack();
    // The small one stays easy to reach, and the large one behind everybody else.
    assertThat(planned).hasSizeGreaterThan(2).startsWith(front.id()).endsWith(back.id());
  }

  @Test
  void anUnknownWeightIsSaidAndNeverTakenForZero() {
    Newcomer unweighed = newcomer("18", null, false);
    Newcomer guessed = newcomer("16", 1200, false);
    plan.update(List.of(unweighed, guessed), true, situation());
    Outlook outlook = plan.outlook(situation());
    assertThat(outlook.cymbals().get(0).warnings()).anyMatch(each -> each.contains("is unknown"));
    assertThat(outlook.cymbals().get(1).warnings()).anyMatch(each -> each.contains("an estimate"));
    assertThat(outlook.warnings()).anyMatch(each -> each.contains("not counted as zero"));
    Load all =
        outlook.drawers().stream()
            .map(each -> each.load(outlook.facts()))
            .reduce(Load.NONE, Load::plus);
    assertThat(all).isEqualTo(new Load(0, 1200, 0, 1, 1));

    // Weighed later: the plan notices, and the warning goes.
    Newcomer weighed = new Newcomer(unweighed.key(), null, "It", "CRASH", inches("18"), 1500, true);
    plan.update(List.of(weighed, guessed), true, situation());
    assertThat(plan.outlook(situation()).cymbals().getFirst().warnings()).isEmpty();
  }

  @Test
  void theOwnersChoiceStaysAndNobodyElseMoves() {
    List<Newcomer> batch = mixed(6);
    plan.update(batch, true, situation());
    Map<UUID, String> before = columns();
    UUID key = batch.getFirst().key();

    plan.choose(key, fixture.second.id(), 4, null, situation());
    assertThat(place(batch.getFirst()).compartment()).isEqualTo(4);
    batch.stream()
        .skip(1)
        .forEach(
            each -> assertThat(column(plan.require(each.key()))).isEqualTo(before.get(each.key())));
    assertThat(plan.outlook(situation()).cymbals().getFirst().reasons())
        .startsWith("You chose this place.");

    // A later calculation leaves it alone, too.
    plan.recalculate(situation());
    assertThat(place(batch.getFirst()).compartment()).isEqualTo(4);
    plan.release(key, situation());
    assertThat(plan.require(key).chosenByOwner()).isFalse();
    plan.recalculate(situation());
    assertThat(columns()).isEqualTo(before);
  }

  @Test
  void theOwnerCanChooseThePositionButNotBeyondTheLimits() {
    fixture.put(fixture.measured("14", 900), fixture.first, 2);
    fixture.put(fixture.measured("16", 900), fixture.first, 2);
    Newcomer cymbal = measured("18", 1500);
    plan.update(List.of(cymbal), true, situation());
    plan.choose(cymbal.key(), fixture.first.id(), 2, 1, situation());
    assertThat(plan.outlook(situation()).cymbals().getFirst().frontToBack()).isEqualTo(1);
    assertThatThrownBy(() -> plan.choose(cymbal.key(), fixture.first.id(), 2, 3, situation()))
        .isInstanceOf(RuleViolationException.class);

    fixture.second.limit(1, new CompartmentLimits(null, null, inches("16"), null));
    assertThatThrownBy(() -> plan.choose(cymbal.key(), fixture.second.id(), 1, null, situation()))
        .hasMessage("The cymbal is too large for this column");
    assertThat(place(cymbal).compartment()).isEqualTo(2);
  }

  @Test
  void whoeverIsRegisteredKeepsThePlaceWhenTheRestChanges() {
    List<Newcomer> batch = mixed(7);
    plan.update(batch, true, situation());
    Map<UUID, String> before = columns();

    // Six of seven were registered. Nothing changed, so nothing is calculated again.
    List<Newcomer> after = new ArrayList<>();
    for (Newcomer each : batch.subList(0, 6)) {
      after.add(registered(each));
    }
    after.add(batch.get(6));
    plan.update(after, true, situation());
    assertThat(columns()).isEqualTo(before);
    assertThat(plan.status()).isEqualTo(Status.READY);

    // The seventh turns out to be large. Only its place may change.
    Newcomer corrected =
        new Newcomer(batch.get(6).key(), null, "It", "RIDE", inches("22"), 3000, true);
    after.set(6, corrected);
    plan.update(after, true, situation());
    batch
        .subList(0, 6)
        .forEach(
            each -> assertThat(column(plan.require(each.key()))).isEqualTo(before.get(each.key())));

    after.set(6, registered(corrected));
    plan.update(after, true, situation());
    assertThat(plan.status()).isEqualTo(Status.AWAITING_PHYSICAL_PLACEMENT);
    assertThat(plan.cymbals()).hasSize(7);
  }

  @Test
  void puttingThemAwayInAnyOrderLeadsToThePlannedOrder() {
    limitAll(new CompartmentLimits(null, null, inches("6"), null));
    fixture.first.limit(3, CompartmentLimits.UNKNOWN);
    CymbalFacts standing = fixture.put(fixture.measured("16", 1200), fixture.first, 3);
    List<Newcomer> batch =
        List.of(measured("20", 2500), measured("10", 300), measured("18", 1500), measured("14", 9));
    plan.update(batch, true, situation());
    List<Newcomer> registered = batch.stream().map(this::registered).toList();
    plan.update(registered, true, situation());
    List<UUID> planned =
        plan.outlook(situation()).drawers().getFirst().compartment(3).frontToBack();
    assertThat(planned).hasSize(5).contains(standing.id());
    String madeFor = plan.madeFor();

    for (int next : List.of(2, 0, 3, 1)) {
      PlannedCymbal cymbal = plan.require(batch.get(next).key());
      fixture.first.put(
          fixture.facts.get(cymbal.cymbalId()),
          3,
          plan.indexNow(cymbal, fixture.both),
          Origin.NOT_STORED,
          null,
          fixture.facts,
          Instant.EPOCH);
      plan.placed(cymbal.cymbalId(), Instant.EPOCH);
      assertThat(plan.isOutdated(situation())).isFalse();
    }
    assertThat(fixture.first.compartment(3).frontToBack()).isEqualTo(planned);
    assertThat(plan.madeFor()).isEqualTo(madeFor);
    assertThat(plan.status()).isEqualTo(Status.COMPLETED);
  }

  @Test
  void aChangeInTheDrawersIsNoticed() {
    List<Newcomer> batch = mixed(3);
    plan.update(batch, true, situation());
    assertThat(plan.isOutdated(situation())).isFalse();
    fixture.put(fixture.measured("20", 2500), fixture.first, 1);
    assertThat(plan.isOutdated(situation())).isTrue();
    plan.recalculate(situation());
    assertThat(plan.isOutdated(situation())).isFalse();
  }

  @Test
  void aCancelledPlanChangesNoMore() {
    plan.update(mixed(2), false, situation());
    assertThat(plan.status()).isEqualTo(Status.DRAFT);
    plan.cancel();
    assertThat(plan.status()).isEqualTo(Status.CANCELLED);
    assertThatThrownBy(() -> plan.recalculate(situation())).isInstanceOf(ConflictException.class);
  }

  @Test
  void theLargestBatchIsPlannedInAMoment() {
    fill(200);
    long start = System.nanoTime();
    plan.update(mixed(24), true, situation());
    Duration taken = Duration.ofNanos(System.nanoTime() - start);
    System.out.println("Planned 24 cymbals beside 200 in " + taken.toMillis() + " ms");
    assertThat(taken).isLessThan(Duration.ofSeconds(5));
    assertThat(plan.cymbals()).allMatch(each -> each.place() != null);
  }

  private void fill(int count) {
    String[] sizes = {"8", "10", "14", "14", "16", "18", "20", "22"};
    for (int i = 0; i < count; i++) {
      fixture.put(
          fixture.measured(sizes[i % 8], 500 + 37 * (i % 50)),
          i % 3 == 0 ? fixture.first : fixture.second,
          i * 5 % 8 + 1);
    }
  }

  private static List<Newcomer> mixed(int count) {
    String[] sizes = {"20", "14", "18", "10", "16", "22", "15"};
    List<Newcomer> batch = new ArrayList<>();
    for (int i = 0; i < count; i++) {
      batch.add(measured(sizes[i % 7], 700 + 173 * (i % 9)));
    }
    return batch;
  }

  private Newcomer registered(Newcomer before) {
    CymbalFacts facts =
        new CymbalFacts(
            UUID.randomUUID(),
            before.type(),
            before.diameterInches(),
            before.weightGrams(),
            before.measured());
    fixture.facts.put(facts.id(), facts);
    return new Newcomer(
        before.key(),
        facts.id(),
        before.name(),
        before.type(),
        before.diameterInches(),
        before.weightGrams(),
        before.measured());
  }

  private void limitAll(CompartmentLimits limits) {
    for (StorageDrawer drawer : fixture.both) {
      for (int number = 1; number <= 8; number++) {
        drawer.limit(number, limits);
      }
    }
  }

  private double cost(Projection result, List<Newcomer> batch) {
    return batch.stream()
        .mapToDouble(each -> {
          PlannedPlace place = result.placeOf(each.key());
          return result.cost(
              facts(each),
              result.drawer(place.drawerId()),
              place.compartment(),
              AdvisorWeights.DEFAULT);
        })
        .sum();
  }

  private static CymbalFacts facts(Newcomer cymbal) {
    return new CymbalFacts(
        cymbal.key(),
        cymbal.type(),
        cymbal.diameterInches(),
        cymbal.weightGrams(),
        cymbal.measured());
  }

  private PlannedPlace place(Newcomer cymbal) {
    return plan.require(cymbal.key()).place();
  }

  private Map<UUID, String> columns() {
    Map<UUID, String> columns = new HashMap<>();
    plan.cymbals().forEach(each -> columns.put(each.key(), column(each)));
    return columns;
  }

  private static String column(PlannedCymbal cymbal) {
    return cymbal.place().drawerId() + " C" + cymbal.place().compartment();
  }

  private Situation situation() {
    return new Situation(fixture.both, Map.copyOf(fixture.facts), AdvisorWeights.DEFAULT);
  }

  private static Newcomer measured(String inches, int grams) {
    return newcomer(inches, grams, true);
  }

  private static Newcomer newcomer(String inches, Integer grams, boolean measured) {
    return new Newcomer(UUID.randomUUID(), null, "It", "CRASH", inches(inches), grams, measured);
  }

  private static BigDecimal inches(String inches) {
    return new BigDecimal(inches);
  }
}
