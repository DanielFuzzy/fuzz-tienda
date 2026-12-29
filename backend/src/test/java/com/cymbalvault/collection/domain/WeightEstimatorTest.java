package com.cymbalvault.collection.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.cymbalvault.collection.domain.WeightEstimate.Basis;
import com.cymbalvault.collection.domain.WeightEstimate.Confidence;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

class WeightEstimatorTest {

  private static final UUID PAISTE = UUID.randomUUID();
  private static final UUID SABIAN = UUID.randomUUID();
  private static final CymbalModel CRASH_18 = model(PAISTE, "2002", CymbalType.CRASH, "18");

  @Test
  void aSingleOneOfTheModelGivesARangeAndOnlyAFairConfidence() {
    WeightEstimate found = estimate(CRASH_18, weighed(CRASH_18, 1500)).orElseThrow();
    assertThat(found.basis()).isEqualTo(Basis.SAME_MODEL);
    assertThat(found.likely()).isEqualTo(1500);
    assertThat(found.lowest()).isEqualTo(1350);
    assertThat(found.highest()).isEqualTo(1650);
    assertThat(found.confidence()).isEqualTo(Confidence.FAIR);
  }

  @Test
  void theRangeCoversEveryOneOfTheModel() {
    WeightEstimate found =
        estimate(
                CRASH_18, weighed(CRASH_18, 1800), weighed(CRASH_18, 1300), weighed(CRASH_18, 1500))
            .orElseThrow();
    assertThat(found.likely()).isEqualTo(1500);
    assertThat(found.lowest()).isEqualTo(1300);
    assertThat(found.highest()).isEqualTo(1800);
    assertThat(found.confidence()).isEqualTo(Confidence.GOOD);
    assertThat(found.contradictory()).isFalse();
  }

  @Test
  void weightsFarApartLowerTheConfidence() {
    WeightEstimate found =
        estimate(
                CRASH_18, weighed(CRASH_18, 1000), weighed(CRASH_18, 1500), weighed(CRASH_18, 1600))
            .orElseThrow();
    assertThat(found.contradictory()).isTrue();
    assertThat(found.confidence()).isEqualTo(Confidence.LOW);
  }

  @Test
  void theSameModelPushesEverythingElseAside() {
    CymbalModel other = model(PAISTE, "2002", CymbalType.CRASH, "18");
    WeightEstimate found =
        estimate(CRASH_18, weighed(CRASH_18, 1500), weighed(other, 2000)).orElseThrow();
    assertThat(found.likely()).isEqualTo(1500);
    assertThat(found.evidence()).hasSize(1);
  }

  @Test
  void anotherSizeOfTheLineIsAdjustedToTheArea() {
    CymbalModel crash16 = model(PAISTE, "2002", CymbalType.CRASH, "16");
    WeightEstimate found = estimate(CRASH_18, weighed(crash16, 1000)).orElseThrow();
    assertThat(found.basis()).isEqualTo(Basis.SAME_LINE);
    assertThat(found.likely()).isEqualTo(1270);
    assertThat(found.lowest()).isEqualTo(1010);
    assertThat(found.highest()).isEqualTo(1520);
    assertThat(found.confidence()).isEqualTo(Confidence.LOW);
  }

  @Test
  void aSizeTooFarAwayAnotherTypeOrAnotherMakerSaysNothingAboutTheLine() {
    assertThat(
            estimate(
                CRASH_18,
                weighed(model(PAISTE, "2002", CymbalType.CRASH, "14"), 900),
                weighed(model(PAISTE, "2002", CymbalType.RIDE, "18"), 1900),
                weighed(model(SABIAN, "2002", CymbalType.CRASH, "18"), 1400)))
        .isEmpty();
  }

  @Test
  void threeOfTheTypeInNearlyTheSameSizeGiveABroadRange() {
    WeighedCymbal first = weighed(model(SABIAN, "AA", CymbalType.CRASH, "18"), 1400);
    WeighedCymbal second = weighed(model(SABIAN, "HHX", CymbalType.CRASH, "18"), 1500);
    assertThat(estimate(CRASH_18, first, second)).isEmpty();
    WeightEstimate found =
        estimate(
                CRASH_18, first, second, weighed(model(SABIAN, "XS", CymbalType.CRASH, "18"), 1600))
            .orElseThrow();
    assertThat(found.basis()).isEqualTo(Basis.SAME_TYPE);
    assertThat(found.likely()).isEqualTo(1500);
    assertThat(found.lowest()).isEqualTo(1050);
    assertThat(found.highest()).isEqualTo(1950);
    assertThat(found.confidence()).isEqualTo(Confidence.LOW);
  }

  @ParameterizedTest
  @EnumSource(names = {"HI_HAT", "BELL", "GONG", "EFFECTS", "OTHER"})
  void typesThatDifferTooMuchAreNotComparedAcrossLines(CymbalType type) {
    WeighedCymbal[] others = new WeighedCymbal[3];
    for (int i = 0; i < others.length; i++) {
      others[i] = weighed(model(SABIAN, "Line " + i, type, "14"), 1000);
    }
    assertThat(estimate(model(PAISTE, "2002", type, "14"), others)).isEmpty();
  }

  @Test
  void hiHatsOnlyFollowTheirOwnModelBecauseAPairLooksLikeASingleOne() {
    CymbalModel top = model(PAISTE, "2002", CymbalType.HI_HAT, "14");
    CymbalModel bottom = model(PAISTE, "2002", CymbalType.HI_HAT, "14");
    assertThat(estimate(top, weighed(bottom, 1300))).isEmpty();
    assertThat(estimate(top, weighed(top, 1000))).isPresent();
    assertThat(estimate(top, weighed(top, 1000), weighed(top, 2200))).isEmpty();
  }

  @Test
  void nothingWeighedMeansNoEstimate() {
    assertThat(estimate(CRASH_18)).isEmpty();
  }

  private static Optional<WeightEstimate> estimate(CymbalModel model, WeighedCymbal... weighed) {
    return WeightEstimator.estimate(model, List.of(weighed));
  }

  private static CymbalModel model(UUID maker, String line, CymbalType type, String inches) {
    return new CymbalModel(
        UUID.randomUUID(), maker, line, "Any", type, new Diameter(new BigDecimal(inches)), null);
  }

  private static WeighedCymbal weighed(CymbalModel model, int grams) {
    return new WeighedCymbal(
        UUID.randomUUID(),
        "Any",
        model.id(),
        model.manufacturerId(),
        model.productLine(),
        model.type(),
        model.diameter().inches(),
        grams);
  }
}
