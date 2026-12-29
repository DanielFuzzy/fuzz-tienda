package com.cymbalvault.collection.domain;

import com.cymbalvault.collection.domain.WeightEstimate.Basis;
import com.cymbalvault.collection.domain.WeightEstimate.Confidence;
import java.math.BigDecimal;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.IntStream;

/**
 * Estimates a weight from cymbals that were weighed. Fixed rules, so the same evidence always gives
 * the same answer. The best kind of evidence wins, kinds are never mixed. The numbers are
 * judgements.
 */
public final class WeightEstimator {

  /** In percent. Whole numbers, so that no fraction pushes a result over the next step. */
  private static final int SAME_MODEL_MARGIN = 10;

  private static final int SAME_LINE_MARGIN = 20;
  private static final int SAME_TYPE_MARGIN = 30;

  private static final double SAME_LINE_INCHES = 2;
  private static final double SAME_TYPE_INCHES = 1;
  private static final int ENOUGH_OF_A_TYPE = 3;
  private static final int MANY_OF_A_MODEL = 3;

  /** If the heaviest weighs so many times as much as the lightest, something doesn't fit. */
  private static final double CONTRADICTION = 1.5;

  /** The others are too different among themselves to say anything about each other. */
  private static final Set<CymbalType> COMPARABLE_TYPES =
      EnumSet.of(
          CymbalType.CRASH,
          CymbalType.RIDE,
          CymbalType.CRASH_RIDE,
          CymbalType.SPLASH,
          CymbalType.CHINA);

  private static final int STEP = 10;

  private WeightEstimator() {}

  /** Empty when too little was weighed. The model must not come from the evidence itself. */
  public static Optional<WeightEstimate> estimate(CymbalModel model, List<WeighedCymbal> weighed) {
    BigDecimal size = model.diameter().inches();
    List<WeighedCymbal> sameModel =
        near(weighed, size, Double.MAX_VALUE, each -> each.modelId().equals(model.id()));
    boolean hiHat = model.type() == CymbalType.HI_HAT;
    if (!sameModel.isEmpty()) {
      WeightEstimate found = from(Basis.SAME_MODEL, SAME_MODEL_MARGIN, size, sameModel);
      // One of them may be a pair and the other a single one. Nothing tells which this is.
      return hiHat && found.contradictory() ? Optional.empty() : Optional.of(found);
    }
    if (hiHat) {
      return Optional.empty();
    }
    List<WeighedCymbal> sameLine =
        near(
            weighed,
            size,
            SAME_LINE_INCHES,
            each ->
                each.type() == model.type()
                    && each.manufacturerId().equals(model.manufacturerId())
                    && each.productLine().equalsIgnoreCase(model.productLine()));
    if (!sameLine.isEmpty()) {
      return Optional.of(from(Basis.SAME_LINE, SAME_LINE_MARGIN, size, sameLine));
    }
    List<WeighedCymbal> sameType =
        COMPARABLE_TYPES.contains(model.type())
            ? near(weighed, size, SAME_TYPE_INCHES, each -> each.type() == model.type())
            : List.of();
    return sameType.size() < ENOUGH_OF_A_TYPE
        ? Optional.empty()
        : Optional.of(from(Basis.SAME_TYPE, SAME_TYPE_MARGIN, size, sameType));
  }

  private static List<WeighedCymbal> near(
      List<WeighedCymbal> weighed, BigDecimal size, double inches, Predicate<WeighedCymbal> alike) {
    return weighed.stream()
        .filter(alike)
        .filter(each -> distance(each, size) <= inches)
        .sorted(
            Comparator.comparingDouble((WeighedCymbal each) -> distance(each, size))
                .thenComparing(WeighedCymbal::grams)
                .thenComparing(WeighedCymbal::id))
        .toList();
  }

  private static double distance(WeighedCymbal cymbal, BigDecimal size) {
    return cymbal.diameterInches().subtract(size).abs().doubleValue();
  }

  private static WeightEstimate from(
      Basis basis, int margin, BigDecimal size, List<WeighedCymbal> evidence) {
    double[] grams =
        evidence.stream()
            .mapToDouble(each -> each.grams() * areaRatio(size, each.diameterInches()))
            .sorted()
            .toArray();
    double lightest = grams[0];
    double heaviest = grams[grams.length - 1];
    double middle =
        IntStream.of((grams.length - 1) / 2, grams.length / 2)
            .mapToDouble(index -> grams[index])
            .average()
            .orElseThrow();
    boolean contradictory = heaviest > lightest * CONTRADICTION;
    return new WeightEstimate(
        basis,
        // The range is never narrower than what was found.
        Math.max(
            STEP,
            (int) Math.floor(Math.min(lightest, middle * (100 - margin) / 100) / STEP) * STEP),
        Math.max(STEP, (int) Math.round(middle / STEP) * STEP),
        (int) Math.ceil(Math.max(heaviest, middle * (100 + margin) / 100) / STEP) * STEP,
        confidence(basis, grams.length, contradictory),
        contradictory,
        evidence);
  }

  private static double areaRatio(BigDecimal size, BigDecimal other) {
    double ratio = size.doubleValue() / other.doubleValue();
    return ratio * ratio;
  }

  private static Confidence confidence(Basis basis, int count, boolean contradictory) {
    if (basis != Basis.SAME_MODEL || contradictory) {
      return Confidence.LOW;
    }
    return count >= MANY_OF_A_MODEL ? Confidence.GOOD : Confidence.FAIR;
  }
}
