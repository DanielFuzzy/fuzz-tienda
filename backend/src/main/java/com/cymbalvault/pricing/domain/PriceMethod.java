package com.cymbalvault.pricing.domain;

import com.cymbalvault.pricing.domain.Evidence.Use;
import com.cymbalvault.pricing.domain.PriceSuggestion.Confidence;
import com.cymbalvault.pricing.domain.PriceSuggestion.Inputs;
import com.cymbalvault.pricing.domain.PriceSuggestion.Reason;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Turns evidence into a price by rules, so the same evidence always gives the same price. Change
 * {@link #VERSION} together with any rule, because suggestions are kept with it.
 */
public final class PriceMethod {

  public static final int VERSION = 4;

  static final int ENOUGH_SALES = 2;
  static final int ENOUGH_PRICES = 3;
  private static final int MANY_SALES = 4;
  private static final int RECENT_YEARS = 2;
  private static final int UNSOLD_DAYS = 60;

  private final List<String> grades;

  /**
   * @param grades the grades of condition from best to worst
   */
  public PriceMethod(List<String> grades) {
    this.grades = List.copyOf(grades);
  }

  /**
   * @param found all of one market. Whether it counts is decided here
   */
  public PriceSuggestion suggest(
      UUID cymbalId, Market market, List<Evidence> found, Inputs inputs, Instant now) {
    LocalDate today = now.atOffset(ZoneOffset.UTC).toLocalDate();
    List<Evidence> evidence = judge(found, inputs.grade(), today);
    List<BigDecimal> prices =
        evidence.stream().filter(Evidence::counted).map(Evidence::price).sorted().toList();
    int sales = countSales(evidence);
    if (sales < ENOUGH_SALES && prices.size() < ENOUGH_PRICES) {
      return new PriceSuggestion(
          UUID.randomUUID(),
          cymbalId,
          market,
          now,
          VERSION,
          null,
          null,
          null,
          null,
          inputs,
          evidence,
          List.of(Reason.TOO_LITTLE_EVIDENCE));
    }
    List<Reason> reasons = new ArrayList<>();
    reasons.add(sales == prices.size() ? Reason.FROM_SALES : Reason.ASKING_PRICES_COUNTED);
    boolean older = evidence.stream().anyMatch(each -> each.counted() && old(each, today));
    if (older) {
      reasons.add(Reason.OLDER_SALES_COUNTED);
    }
    if (evidence.stream().anyMatch(each -> each.counted() && similar(each))) {
      reasons.add(Reason.SIMILAR_COUNTED);
    }

    // The outer quarters on both sides are left out, which needs at least four prices.
    int outer = prices.size() / 4;
    BigDecimal lowest = whole(prices.get(outer));
    BigDecimal highest = whole(prices.get(prices.size() - 1 - outer));
    BigDecimal price =
        whole(middle(prices.get((prices.size() - 1) / 2), prices.get(prices.size() / 2)));
    if (sales == prices.size()) {
      BigDecimal offered = middleOfOffers(evidence);
      if (offered != null && offered.compareTo(price) < 0) {
        price = offered;
        lowest = lowest.min(offered);
        reasons.add(Reason.OTHERS_ASK_LESS);
      } else if (offered != null && offered.compareTo(highest) > 0) {
        reasons.add(Reason.OTHERS_ASK_MORE);
      }
    }
    if (inputs.sameModelForSale() > 0) {
      price = whole(middle(lowest, price));
      reasons.add(Reason.OTHERS_FOR_SALE);
    }
    if (inputs.offeredFor() != null
        && inputs.offeredSince() != null
        && !inputs.offeredSince().isAfter(today.minusDays(UNSOLD_DAYS))
        && inputs.offeredFor().compareTo(price) <= 0) {
      price = whole(inputs.offeredFor().max(lowest));
      reasons.add(Reason.NOT_SOLD_SO_FAR);
    }

    boolean unsure = false;
    if (inputs.grade() == null) {
      reasons.add(Reason.NOT_ASSESSED);
      unsure = true;
    } else if (inputs.defects() > 0) {
      reasons.add(Reason.DAMAGE_NOT_PRICED);
      unsure = true;
    }
    // The price says what buyers pay. What the owner needs is shown, but doesn't raise it.
    if (inputs.cost() == null) {
      reasons.add(Reason.COST_UNKNOWN);
    } else if (price.compareTo(inputs.cost()) < 0) {
      reasons.add(Reason.BELOW_COST);
    } else if (inputs.target() != null && price.compareTo(inputs.target()) < 0) {
      reasons.add(Reason.BELOW_TARGET);
    }
    BigDecimal suggested = price;
    if (evidence.stream()
        .anyMatch(each -> each.use() == Use.NEW_PRICE && each.price().compareTo(suggested) <= 0)) {
      reasons.add(Reason.NEW_ONE_IS_CHEAPER);
    }
    return new PriceSuggestion(
        UUID.randomUUID(),
        cymbalId,
        market,
        now,
        VERSION,
        lowest,
        price,
        highest,
        older ? Confidence.LOW : confidence(evidence, sales, unsure),
        inputs,
        evidence,
        reasons);
  }

  /** What others ask for now. Null when there are too few of them to compare with. */
  private static BigDecimal middleOfOffers(List<Evidence> evidence) {
    List<BigDecimal> offers =
        evidence.stream()
            .filter(each -> each.use() == Use.ONLY_ASKED)
            .map(Evidence::price)
            .sorted()
            .toList();
    return offers.size() < ENOUGH_PRICES
        ? null
        : whole(middle(offers.get((offers.size() - 1) / 2), offers.get(offers.size() / 2)));
  }

  private List<Evidence> judge(List<Evidence> found, String grade, LocalDate today) {
    Set<String> seen = new HashSet<>();
    List<Evidence> recent =
        found.stream()
            .sorted(Comparator.comparing(Evidence::day).reversed())
            .map(
                each -> each.as(seen.add(identity(each)) ? use(each, grade, today) : Use.DUPLICATE))
            .toList();
    List<Evidence> judged = withSimilar(withOlderSales(recent, grade), grade);
    // A few sales say more than any number of asking prices.
    return countSales(judged) < ENOUGH_SALES
        ? judged
        : judged.stream()
            .map(each ->
                each.counted() && each.kind() == PriceKind.ASKED ? each.as(Use.ONLY_ASKED) : each)
            .toList();
  }

  /** Older sales only stand in when there are too few recent ones, and only if that is enough. */
  private List<Evidence> withOlderSales(List<Evidence> recent, String grade) {
    if (countSales(recent) >= ENOUGH_SALES) {
      return recent;
    }
    List<Evidence> all =
        recent.stream()
            .map(each ->
                each.use() == Use.TOO_OLD && each.kind() == PriceKind.SOLD
                    ? each.as(byCondition(each, grade))
                    : each)
            .toList();
    return countSales(all) < ENOUGH_SALES ? recent : all;
  }

  /** Similar models only stand in when there are too few prices, and only if that is enough. */
  private List<Evidence> withSimilar(List<Evidence> judged, String grade) {
    if (enough(judged)) {
      return judged;
    }
    List<Evidence> all =
        judged.stream()
            .map(each ->
                each.use() == Use.OTHER_MODEL && each.kind() != PriceKind.NEW
                    ? each.as(byCondition(each, grade))
                    : each)
            .toList();
    return enough(all) ? all : judged;
  }

  private static boolean enough(List<Evidence> evidence) {
    return countSales(evidence) >= ENOUGH_SALES
        || evidence.stream().filter(Evidence::counted).count() >= ENOUGH_PRICES;
  }

  private static boolean similar(Evidence each) {
    return each.source() == Evidence.Source.WEB_SIMILAR;
  }

  private static boolean old(Evidence each, LocalDate today) {
    return each.day().isBefore(today.minusYears(RECENT_YEARS));
  }

  private Use use(Evidence each, String grade, LocalDate today) {
    if (old(each, today)) {
      return Use.TOO_OLD;
    }
    if (similar(each)) {
      return Use.OTHER_MODEL;
    }
    if (each.kind() == PriceKind.NEW) {
      return Use.NEW_PRICE;
    }
    return byCondition(each, grade);
  }

  private Use byCondition(Evidence each, String grade) {
    boolean known = grade != null && each.grade() != null;
    return known && Math.abs(grades.indexOf(grade) - grades.indexOf(each.grade())) > 1
        ? Use.OTHER_CONDITION
        : Use.COUNTED;
  }

  /** Own sales are all different, whatever they look like. */
  private static String identity(Evidence each) {
    if (each.source() == Evidence.Source.OWN_SALE) {
      return UUID.randomUUID().toString();
    }
    boolean found = each.source() == Evidence.Source.WEB || similar(each);
    // A page that a search found can list several offers.
    return each.url() != null && !found
        ? each.url()
        : each.title().toLowerCase() + '|' + each.price().stripTrailingZeros() + '|' + each.day();
  }

  private static int countSales(List<Evidence> evidence) {
    return (int)
        evidence.stream().filter(each -> each.counted() && each.kind() == PriceKind.SOLD).count();
  }

  private static Confidence confidence(List<Evidence> evidence, int sales, boolean unsure) {
    boolean gradesKnown =
        evidence.stream().filter(Evidence::counted).allMatch(each -> each.grade() != null);
    if (sales < ENOUGH_SALES || (unsure && sales < MANY_SALES)) {
      return Confidence.LOW;
    }
    return sales >= MANY_SALES && gradesKnown && !unsure ? Confidence.HIGH : Confidence.MEDIUM;
  }

  private static BigDecimal middle(BigDecimal one, BigDecimal other) {
    return one.add(other).divide(BigDecimal.TWO, RoundingMode.HALF_UP);
  }

  private static BigDecimal whole(BigDecimal price) {
    BigDecimal rounded = price.setScale(0, RoundingMode.HALF_UP);
    return rounded.signum() == 0 ? BigDecimal.ONE : rounded;
  }
}
