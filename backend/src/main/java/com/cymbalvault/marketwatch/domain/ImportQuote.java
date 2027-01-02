package com.cymbalvault.marketwatch.domain;

import static com.cymbalvault.marketwatch.domain.EstafetaRates.BOX_HEIGHT_CM;
import static com.cymbalvault.marketwatch.domain.EstafetaRates.BOX_MARGIN_CM;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * What a cymbal costs delivered to the owner in Mexico, imported through Estafeta Members: the
 * price, eBay's shipping to Laredo, Texas sales tax, Estafeta's fee with delivery in Mexico, the
 * Mexican import tax and IVA on the fee. Plain rules of {@link EstafetaRates}, in US dollars, so
 * that the same input always gives the same total.
 *
 * @param outcome whether there is a total at all
 * @param shipping null when eBay's cost to Laredo is not known; then it is counted as nothing in
 *     the total, which then says "without shipping", and never as free
 * @param total null unless {@link Outcome#QUOTED}
 * @param importRate the share of the price paid as import tax, such as 0.19
 * @param realKilos what it weighs, or zero when nothing says it
 * @param salesTaxBase what the sales tax is charged on
 * @param feeBase the fee before the kilos above those included
 * @param extraKilos the kilos above those included, rounded up
 * @param longestCm the longest side of the box
 * @param girthCm the longest side and twice each other side
 */
public record ImportQuote(
    Outcome outcome,
    BigDecimal price,
    BigDecimal shipping,
    BigDecimal salesTax,
    BigDecimal fee,
    BigDecimal importTax,
    BigDecimal iva,
    BigDecimal total,
    BigDecimal importRate,
    BigDecimal volumetricKilos,
    BigDecimal chargeableKilos,
    BigDecimal realKilos,
    BigDecimal salesTaxBase,
    BigDecimal feeBase,
    BigDecimal extraKilos,
    BigDecimal longestCm,
    BigDecimal girthCm) {

  public enum Outcome {
    QUOTED,
    /** Worth more than Estafeta Members takes: a formal import, quoted by Estafeta itself. */
    ASK_ESTAFETA,
    TOO_HEAVY,
    TOO_LARGE
  }

  /** A box in centimetres, the longest side first once it is measured. */
  public record Box(BigDecimal length, BigDecimal width, BigDecimal height) {

    public Box {
      if (length == null || width == null || height == null) {
        throw new IllegalArgumentException("A box needs three sides");
      }
      if (length.signum() <= 0 || width.signum() <= 0 || height.signum() <= 0) {
        throw new IllegalArgumentException("The sides of a box are above zero");
      }
    }

    /** The diameter and {@link EstafetaRates#BOX_MARGIN_CM}, square, and the usual height. */
    public static Box forCymbal(BigDecimal diameterInches) {
      BigDecimal side =
          diameterInches
              .multiply(new BigDecimal("2.54"))
              .add(BOX_MARGIN_CM)
              .setScale(1, RoundingMode.HALF_UP);
      return new Box(side, side, BOX_HEIGHT_CM);
    }

    public BigDecimal longest() {
      return length.max(width).max(height);
    }

    /** The longest side and twice each of the others. */
    public BigDecimal girth() {
      BigDecimal sum = length.add(width).add(height);
      BigDecimal longest = longest();
      return longest.add(sum.subtract(longest).multiply(BigDecimal.TWO));
    }

    BigDecimal volumetricKilos() {
      return length
          .multiply(width)
          .multiply(height)
          .divide(EstafetaRates.VOLUMETRIC_DIVISOR, 2, RoundingMode.HALF_UP);
    }
  }

  /**
   * @param price in US dollars, the current bid of an auction
   * @param shipping eBay's cost to Laredo in US dollars, or null when it is not known
   * @param grams what it really weighs, or null when nothing says it: then the box decides
   * @param madeIn ISO 3166 code of the country of manufacture, or null: then up to {@link
   *     EstafetaRates#TAX_FREE_UP_TO} nothing is charged, and above it the higher tax
   */
  public static ImportQuote of(
      BigDecimal price, BigDecimal shipping, Integer grams, Box box, String madeIn) {
    BigDecimal volumetric = box.volumetricKilos();
    BigDecimal real =
        grams == null
            ? BigDecimal.ZERO
            : BigDecimal.valueOf(grams).divide(new BigDecimal("1000"), 3, RoundingMode.HALF_UP);
    BigDecimal chargeable = real.max(volumetric);
    BigDecimal importRate = importRate(price, madeIn);
    BigDecimal taxed =
        cents(
            EstafetaRates.SALES_TAX_ON_SHIPPING && shipping != null ? price.add(shipping) : price);
    BigDecimal feeBase = feeBase(price);
    BigDecimal extra = extraKilos(chargeable);
    Outcome refused =
        price.compareTo(EstafetaRates.MOST_VALUE) > 0
            ? Outcome.ASK_ESTAFETA
            : real.compareTo(EstafetaRates.MOST_KILOS) > 0
                ? Outcome.TOO_HEAVY
                : box.longest().compareTo(EstafetaRates.LONGEST_CM) > 0
                        || box.girth().compareTo(EstafetaRates.MOST_GIRTH_CM) > 0
                    ? Outcome.TOO_LARGE
                    : null;
    if (refused != null) {
      return new ImportQuote(
          refused,
          cents(price),
          shipping == null ? null : cents(shipping),
          null,
          null,
          null,
          null,
          null,
          importRate,
          volumetric,
          chargeable,
          real,
          taxed,
          feeBase,
          extra,
          box.longest(),
          box.girth());
    }
    BigDecimal salesTax = cents(taxed.multiply(EstafetaRates.SALES_TAX));
    BigDecimal fee = cents(feeBase.add(extra.multiply(EstafetaRates.PER_KILO)));
    BigDecimal importTax = cents(price.multiply(importRate));
    BigDecimal iva = cents(fee.multiply(EstafetaRates.IVA));
    BigDecimal total =
        cents(price)
            .add(shipping == null ? BigDecimal.ZERO : cents(shipping))
            .add(salesTax)
            .add(fee)
            .add(importTax)
            .add(iva);
    return new ImportQuote(
        Outcome.QUOTED,
        cents(price),
        shipping == null ? null : cents(shipping),
        salesTax,
        fee,
        importTax,
        iva,
        total,
        importRate,
        volumetric,
        chargeable,
        real,
        taxed,
        feeBase,
        extra,
        box.longest(),
        box.girth());
  }

  /** The fee for goods of this price, before the kilos above those included. */
  static BigDecimal feeBase(BigDecimal price) {
    return price.compareTo(EstafetaRates.LOW_FEE_UP_TO) <= 0
        ? EstafetaRates.LOW_FEE
        : EstafetaRates.FEE;
  }

  /** The kilos above those included, each part of a kilo counted as a whole one. */
  static BigDecimal extraKilos(BigDecimal kilos) {
    BigDecimal above = kilos.subtract(BigDecimal.valueOf(EstafetaRates.KILOS_INCLUDED));
    return above.signum() <= 0 ? BigDecimal.ZERO : above.setScale(0, RoundingMode.CEILING);
  }

  static BigDecimal importRate(BigDecimal price, String madeIn) {
    boolean northAmerican = madeIn != null && EstafetaRates.NORTH_AMERICA.contains(madeIn);
    if ((northAmerican || madeIn == null) && price.compareTo(EstafetaRates.TAX_FREE_UP_TO) <= 0) {
      return BigDecimal.ZERO;
    }
    if (!northAmerican) {
      return EstafetaRates.OTHER_IMPORT_TAX;
    }
    return price.compareTo(EstafetaRates.LOWER_IMPORT_TAX_UP_TO) <= 0
        ? EstafetaRates.LOWER_IMPORT_TAX
        : EstafetaRates.HIGHER_IMPORT_TAX;
  }

  private static BigDecimal cents(BigDecimal amount) {
    return amount.setScale(2, RoundingMode.HALF_UP);
  }
}
