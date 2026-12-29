package com.cymbalvault.collection.domain;

import com.cymbalvault.collection.domain.WeightEstimate.Basis;
import com.cymbalvault.collection.domain.WeightEstimate.Confidence;
import com.cymbalvault.collection.domain.WeightResearch.PublishedWeight;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.stream.DoubleStream;
import java.util.stream.IntStream;

/**
 * Estimates a weight with fixed rules, so the same evidence always gives the same answer. The best
 * kind of evidence wins, kinds are never mixed. The numbers are judgements.
 */
public final class WeightEstimator {

  /** In percent. Whole numbers, so that no fraction pushes a result over the next step. */
  private static final int SAME_MODEL_MARGIN = 10;

  private static final int SAME_LINE_MARGIN = 20;
  private static final int KNOWN_THICKNESS_MARGIN = 20;
  private static final int UNKNOWN_THICKNESS_MARGIN = 30;

  private static final double SAME_LINE_INCHES = 2;
  private static final int MANY = 3;
  private static final int SEVERAL_SOURCES = 2;

  /** If the heaviest weighs so many times as much as the lightest, something doesn't fit. */
  private static final double CONTRADICTION = 1.5;

  /** A stated weight this far from the calculation is another unit, a pair or a mistake. */
  private static final double MOST_TIMES_CALCULATED = 1.7;

  /** Mean thickness of a medium one in centimetres. The other types differ too much for that. */
  private static final Map<CymbalType, Double> USUAL_THICKNESS =
      Map.of(
          CymbalType.CRASH, 0.100,
          CymbalType.RIDE, 0.130,
          CymbalType.CRASH_RIDE, 0.112,
          CymbalType.HI_HAT, 0.125,
          CymbalType.SPLASH, 0.065,
          CymbalType.CHINA, 0.090);

  private static final double CENTIMETRES = 2.54;
  private static final int STEP = 10;

  private WeightEstimator() {}

  /** Empty when nothing says enough. The cymbal itself must not be among the weighed ones. */
  public static Optional<WeightEstimate> estimate(
      CymbalTraits cymbal, List<WeighedCymbal> weighed, WeightResearch research) {
    boolean hiHat = cymbal.type() == CymbalType.HI_HAT;
    Optional<WeightEstimate> own =
        fromWeighed(
            Basis.SAME_MODEL,
            SAME_MODEL_MARGIN,
            cymbal,
            weighed,
            each -> each.traits().sameModelAs(cymbal));
    Optional<WeightEstimate> calculated = calculate(cymbal, research);
    return own.filter(each -> !each.contradictory())
        .or(() -> published(research, calculated))
        // Of two hi-hats that differ a lot, one may be a pair. Nothing tells which this is.
        .or(() -> own.filter(_ -> !hiHat))
        .or(() -> hiHat ? Optional.empty() : fromLine(cymbal, weighed))
        .or(() -> calculated);
  }

  private static Optional<WeightEstimate> fromLine(
      CymbalTraits cymbal, List<WeighedCymbal> weighed) {
    Thickness thickness = Thickness.in(cymbal.name());
    return fromWeighed(
        Basis.SAME_LINE,
        SAME_LINE_MARGIN,
        cymbal,
        weighed,
        each ->
            each.traits().sameLineAs(cymbal)
                && Thickness.in(each.traits().name()) == thickness
                && distance(each, cymbal) <= SAME_LINE_INCHES);
  }

  private static Optional<WeightEstimate> fromWeighed(
      Basis basis,
      int margin,
      CymbalTraits cymbal,
      List<WeighedCymbal> weighed,
      Predicate<WeighedCymbal> alike) {
    List<WeighedCymbal> evidence =
        weighed.stream()
            .filter(alike)
            .sorted(
                Comparator.comparingDouble((WeighedCymbal each) -> distance(each, cymbal))
                    .thenComparing(WeighedCymbal::grams)
                    .thenComparing(WeighedCymbal::id))
            .toList();
    if (evidence.isEmpty()) {
      return Optional.empty();
    }
    DoubleStream grams =
        evidence.stream().mapToDouble(each -> each.grams() * area(cymbal) / area(each.traits()));
    Confidence most =
        basis != Basis.SAME_MODEL
            ? Confidence.LOW
            : evidence.size() >= MANY ? Confidence.GOOD : Confidence.FAIR;
    return Optional.of(range(basis, margin, grams, most, null, evidence, List.of()));
  }

  private static Optional<WeightEstimate> published(
      WeightResearch research, Optional<WeightEstimate> calculated) {
    List<PublishedWeight> plausible =
        research.weights().stream()
            .filter(each ->
                calculated.isEmpty()
                    || (each.grams() <= calculated.get().likely() * MOST_TIMES_CALCULATED
                        && each.grams() >= calculated.get().likely() / MOST_TIMES_CALCULATED))
            .toList();
    if (plausible.isEmpty()) {
      return Optional.empty();
    }
    Confidence most = plausible.size() >= SEVERAL_SOURCES ? Confidence.GOOD : Confidence.FAIR;
    return Optional.of(
        range(
            Basis.PUBLISHED,
            SAME_MODEL_MARGIN,
            plausible.stream().mapToDouble(PublishedWeight::grams),
            most,
            null,
            List.of(),
            plausible));
  }

  /** Area times mean thickness times density. */
  private static Optional<WeightEstimate> calculate(CymbalTraits cymbal, WeightResearch research) {
    Double usual = USUAL_THICKNESS.get(cymbal.type());
    if (usual == null) {
      return Optional.empty();
    }
    Thickness named = Thickness.in(cymbal.name());
    Thickness thickness = named == null ? research.thickness() : named;
    double factor = thickness == null ? 1 : thickness.factor();
    double density = density(cymbal.alloy() == null ? research.alloy() : cymbal.alloy());
    return Optional.of(
        range(
            Basis.CALCULATED,
            thickness == null ? UNKNOWN_THICKNESS_MARGIN : KNOWN_THICKNESS_MARGIN,
            DoubleStream.of(area(cymbal) * usual * factor * density),
            Confidence.LOW,
            thickness,
            List.of(),
            List.of()));
  }

  /** In grams per cubic centimetre. The alloys of cymbals differ by a few percent only. */
  private static double density(String alloy) {
    String name = alloy == null ? "" : alloy.toLowerCase(Locale.ROOT);
    if (name.contains("brass") || name.contains("latón") || name.contains("ms63")) {
      return 8.45;
    }
    return name.contains("b8") ? 8.8 : 8.7;
  }

  /** In square centimetres. */
  private static double area(CymbalTraits cymbal) {
    double radius = cymbal.diameterInches().doubleValue() * CENTIMETRES / 2;
    return Math.PI * radius * radius;
  }

  private static double distance(WeighedCymbal cymbal, CymbalTraits other) {
    return cymbal.traits().diameterInches().subtract(other.diameterInches()).abs().doubleValue();
  }

  private static WeightEstimate range(
      Basis basis,
      int margin,
      DoubleStream weights,
      Confidence most,
      Thickness thickness,
      List<WeighedCymbal> evidence,
      List<PublishedWeight> sources) {
    double[] grams = weights.sorted().toArray();
    double lightest = grams[0];
    double heaviest = grams[grams.length - 1];
    double middle =
        IntStream.of((grams.length - 1) / 2, grams.length / 2)
            .mapToDouble(index -> grams[index])
            .average()
            .orElseThrow();
    boolean contradictory = heaviest > lightest * CONTRADICTION;
    // The range is never narrower than what was found.
    double low = Math.min(lightest, middle * (100 - margin) / 100);
    double high = Math.max(heaviest, middle * (100 + margin) / 100);
    return new WeightEstimate(
        basis,
        Math.max(STEP, (int) Math.floor(low / STEP) * STEP),
        Math.max(STEP, (int) Math.round(middle / STEP) * STEP),
        (int) Math.ceil(high / STEP) * STEP,
        (int) Math.round(100 * Math.max(middle - low, high - middle) / middle),
        contradictory ? Confidence.LOW : most,
        contradictory,
        thickness,
        evidence,
        sources);
  }
}
