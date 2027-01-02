package com.cymbalvault.marketwatch.domain;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.Set;

/**
 * Everything the quote of an import with Estafeta Members depends on, in one place, with the month
 * it was checked. All amounts in US dollars. From estafetamembers.com, checked against 11 quotes of
 * its own calculator. When a rate changes, change it here and the date with it. See ADR 0066 and
 * issue #138.
 */
public final class EstafetaRates {

  /** When these rates were last compared with Estafeta's calculator. */
  public static final YearMonth CHECKED = YearMonth.of(2026, 12);

  /** Estafeta's address in Laredo, Texas, where eBay sends the cymbal. */
  public static final Destination WAREHOUSE = new Destination("US", "78041");

  /** Texas sales tax for 78041, collected by the marketplace. */
  public static final BigDecimal SALES_TAX = new BigDecimal("0.0825");

  /** Not confirmed. The example of #138 assumes that it is. */
  public static final boolean SALES_TAX_ON_SHIPPING = true;

  /** Goods worth up to this pay the lower fee. */
  public static final BigDecimal LOW_FEE_UP_TO = new BigDecimal("50");

  public static final BigDecimal LOW_FEE = new BigDecimal("10");
  public static final BigDecimal FEE = new BigDecimal("15");

  /** Kilos included in the fee. Each kilo above, or part of one, costs {@link #PER_KILO}. */
  public static final int KILOS_INCLUDED = 2;

  public static final BigDecimal PER_KILO = new BigDecimal("1");

  /** Length × width × height in centimetres, divided by this, gives the volumetric kilos. */
  public static final BigDecimal VOLUMETRIC_DIVISOR = new BigDecimal("5000");

  /**
   * Goods from these countries pay the lower import tax. Estafeta's table goes by the country they
   * come from ("procedencia") and its calculator never asks where they were made.
   */
  public static final Set<String> NORTH_AMERICA = Set.of("US", "CA");

  /**
   * Goods worth up to this pay no import tax. Estafeta's table says so for the United States and
   * Canada, and its help for any order. Goods known to be made elsewhere still count the tax.
   */
  public static final BigDecimal TAX_FREE_UP_TO = new BigDecimal("50");

  /** North American goods worth up to this pay {@link #LOWER_IMPORT_TAX}, above it more. */
  public static final BigDecimal LOWER_IMPORT_TAX_UP_TO = new BigDecimal("117");

  public static final BigDecimal LOWER_IMPORT_TAX = new BigDecimal("0.17");
  public static final BigDecimal HIGHER_IMPORT_TAX = new BigDecimal("0.19");

  /** Goods known to be made anywhere else, or sent from there when it isn't known. */
  public static final BigDecimal OTHER_IMPORT_TAX = new BigDecimal("0.335");

  /** Mexican IVA, charged on Estafeta's fee only. */
  public static final BigDecimal IVA = new BigDecimal("0.16");

  /** Above this it is a formal import, which Estafeta quotes case by case. */
  public static final BigDecimal MOST_VALUE = new BigDecimal("1000");

  public static final BigDecimal MOST_KILOS = new BigDecimal("70");
  public static final BigDecimal LONGEST_CM = new BigDecimal("270");

  /** The length and twice the width and the height. */
  public static final BigDecimal MOST_GIRTH_CM = new BigDecimal("500");

  /** The box of a cymbal: its diameter and this much, square, and {@link #BOX_HEIGHT_CM} high. */
  public static final BigDecimal BOX_MARGIN_CM = new BigDecimal("5");

  public static final BigDecimal BOX_HEIGHT_CM = new BigDecimal("8");

  private EstafetaRates() {}
}
