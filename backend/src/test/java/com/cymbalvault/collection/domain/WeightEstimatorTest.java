package com.cymbalvault.collection.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.cymbalvault.collection.domain.WeightEstimate.Basis;
import com.cymbalvault.collection.domain.WeightEstimate.Confidence;
import com.cymbalvault.collection.domain.WeightResearch.PublishedWeight;
import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

class WeightEstimatorTest {

  private static final CymbalTraits CRASH_18 = crash("Crash", "18");
  private static final CymbalTraits HI_HAT = traits("Hi-Hat", CymbalType.HI_HAT, "14", null);

  @Test
  void aSingleOneOfTheModelGivesARangeAndOnlyAFairConfidence() {
    WeightEstimate found = estimate(CRASH_18, weighed(crash("crash", "18.0"), 1500));
    assertThat(found.basis()).isEqualTo(Basis.SAME_MODEL);
    assertThat(found.likely()).isEqualTo(1500);
    assertThat(found.lowest()).isEqualTo(1350);
    assertThat(found.highest()).isEqualTo(1650);
    assertThat(found.marginPercent()).isEqualTo(10);
    assertThat(found.confidence()).isEqualTo(Confidence.FAIR);
  }

  @Test
  void theRangeCoversEveryOneOfTheModel() {
    WeightEstimate found =
        estimate(
            CRASH_18, weighed(CRASH_18, 1800), weighed(CRASH_18, 1300), weighed(CRASH_18, 1500));
    assertThat(found.likely()).isEqualTo(1500);
    assertThat(found.lowest()).isEqualTo(1300);
    assertThat(found.highest()).isEqualTo(1800);
    assertThat(found.marginPercent()).isEqualTo(20);
    assertThat(found.confidence()).isEqualTo(Confidence.GOOD);
    assertThat(found.contradictory()).isFalse();
  }

  @Test
  void theOwnScaleCountsMoreThanTheWeb() {
    WeightEstimate found =
        estimate(CRASH_18, List.of(weighed(CRASH_18, 1500)), published(1400, 1410)).orElseThrow();
    assertThat(found.basis()).isEqualTo(Basis.SAME_MODEL);
  }

  @Test
  void weightsFarApartLowerTheConfidenceAndLetTheWebDecide() {
    List<WeighedCymbal> apart = List.of(weighed(CRASH_18, 1000), weighed(CRASH_18, 1600));
    WeightEstimate alone = estimate(CRASH_18, apart, WeightResearch.NOTHING).orElseThrow();
    assertThat(alone.contradictory()).isTrue();
    assertThat(alone.confidence()).isEqualTo(Confidence.LOW);
    assertThat(estimate(CRASH_18, apart, published(1500)).orElseThrow().basis())
        .isEqualTo(Basis.PUBLISHED);
  }

  @Test
  void aPublishedWeightIsFairAndTwoThatAgreeAreGood() {
    List<WeighedCymbal> line = List.of(weighed(crash("Crash", "16"), 1000));
    WeightEstimate one = estimate(CRASH_18, line, published(1480)).orElseThrow();
    assertThat(one.basis()).isEqualTo(Basis.PUBLISHED);
    assertThat(one.likely()).isEqualTo(1480);
    assertThat(one.confidence()).isEqualTo(Confidence.FAIR);
    assertThat(one.sources()).extracting(PublishedWeight::url).containsExactly("https://0.test");
    assertThat(estimate(CRASH_18, line, published(1480, 1520)).orElseThrow().confidence())
        .isEqualTo(Confidence.GOOD);
  }

  @Test
  void anImpossiblePublishedWeightIsIgnored() {
    // Pounds taken for grams, a parcel, and a pair of hi-hats.
    assertThat(estimate(CRASH_18, List.of(), published(3, 4000)).orElseThrow().basis())
        .isEqualTo(Basis.CALCULATED);
    assertThat(estimate(HI_HAT, List.of(), published(2300)).orElseThrow().basis())
        .isEqualTo(Basis.CALCULATED);
  }

  @Test
  void anotherSizeOfTheLineIsAdjustedToTheArea() {
    WeightEstimate found = estimate(CRASH_18, weighed(crash("Crash", "16"), 1000));
    assertThat(found.basis()).isEqualTo(Basis.SAME_LINE);
    assertThat(found.likely()).isEqualTo(1270);
    assertThat(found.lowest()).isEqualTo(1010);
    assertThat(found.highest()).isEqualTo(1520);
    assertThat(found.confidence()).isEqualTo(Confidence.LOW);
  }

  @Test
  void aSizeTooFarAwayAnotherThicknessOrAnotherTypeSaysNothingAboutTheLine() {
    assertThat(
            estimate(
                    CRASH_18,
                    weighed(crash("Crash", "14"), 900),
                    weighed(crash("Thin Crash", "18"), 1200),
                    weighed(traits("Crash", CymbalType.RIDE, "18", null), 1900))
                .basis())
        .isEqualTo(Basis.CALCULATED);
  }

  @ParameterizedTest
  @CsvSource(
      nullValues = "none",
      value = {
        "Crash, CRASH, 18, B20, 1430, none, 30",
        "Thin Crash, CRASH, 18, B20, 1240, THIN, 20",
        "Medium Thin Crash, CRASH, 18, B20, 1340, MEDIUM_THIN, 20",
        "Rock Crash, CRASH, 18, B20, 1710, HEAVY, 20",
        "Crash, CRASH, 18, Brass, 1390, none, 30",
        "Ride, RIDE, 20, none, 2290, none, 30",
        "Top, HI_HAT, 14, none, 1080, none, 30",
        "Splash, SPLASH, 10, none, 290, none, 30",
      })
  void withoutEvidenceTheMaterialTheThicknessAndTheSizeDecide(
      String name,
      CymbalType type,
      String inches,
      String alloy,
      int grams,
      Thickness thickness,
      int margin) {
    WeightEstimate found = estimate(traits(name, type, inches, alloy));
    assertThat(found.basis()).isEqualTo(Basis.CALCULATED);
    assertThat(found.likely()).isEqualTo(grams);
    assertThat(found.thickness()).isEqualTo(thickness);
    assertThat(found.marginPercent()).isEqualTo(margin);
    assertThat(found.confidence()).isEqualTo(Confidence.LOW);
  }

  @Test
  void theSearchCanTellThicknessAndMaterialUnlessTheyAreKnown() {
    var research = new WeightResearch(List.of(), Thickness.HEAVY, "Brass");
    assertThat(estimate(CRASH_18, List.of(), research).orElseThrow().likely()).isEqualTo(1660);
    CymbalTraits known = traits("Thin Crash", CymbalType.CRASH, "18", "B20");
    assertThat(estimate(known, List.of(), research).orElseThrow().likely()).isEqualTo(1240);
  }

  @ParameterizedTest
  @EnumSource(names = {"BELL", "GONG", "EFFECTS", "OTHER"})
  void typesThatDifferTooMuchAreNotCalculated(CymbalType type) {
    CymbalTraits cymbal = traits("Any", type, "14", null);
    assertThat(estimate(cymbal, List.of(), WeightResearch.NOTHING)).isEmpty();
    assertThat(estimate(cymbal, List.of(), published(3100))).isPresent();
  }

  @Test
  void hiHatsThatDifferLikeAPairAndASingleOneAreNoEvidence() {
    assertThat(estimate(HI_HAT, weighed(HI_HAT, 1000)).basis()).isEqualTo(Basis.SAME_MODEL);
    assertThat(estimate(HI_HAT, weighed(HI_HAT, 1000), weighed(HI_HAT, 2200)).basis())
        .isEqualTo(Basis.CALCULATED);
    CymbalTraits smaller = traits("Hi-Hat", CymbalType.HI_HAT, "13", null);
    assertThat(estimate(HI_HAT, weighed(smaller, 1900)).basis()).isEqualTo(Basis.CALCULATED);
  }

  private static WeightEstimate estimate(CymbalTraits cymbal, WeighedCymbal... weighed) {
    return estimate(cymbal, Arrays.asList(weighed), WeightResearch.NOTHING).orElseThrow();
  }

  private static Optional<WeightEstimate> estimate(
      CymbalTraits cymbal, List<WeighedCymbal> weighed, WeightResearch research) {
    return WeightEstimator.estimate(cymbal, weighed, research);
  }

  private static WeightResearch published(int... grams) {
    List<PublishedWeight> weights = new java.util.ArrayList<>();
    for (int each : grams) {
      weights.add(new PublishedWeight(each, "https://" + weights.size() + ".test"));
    }
    return new WeightResearch(weights, null, null);
  }

  private static CymbalTraits crash(String name, String inches) {
    return traits(name, CymbalType.CRASH, inches, null);
  }

  private static CymbalTraits traits(String name, CymbalType type, String inches, String alloy) {
    return new CymbalTraits("Paiste", "2002", name, type, new BigDecimal(inches), alloy);
  }

  private static WeighedCymbal weighed(CymbalTraits traits, int grams) {
    return new WeighedCymbal(UUID.randomUUID(), "Any", traits, grams);
  }
}
