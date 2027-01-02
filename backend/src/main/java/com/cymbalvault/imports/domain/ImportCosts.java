package com.cymbalvault.imports.domain;

import com.cymbalvault.shared.domain.Money;
import java.math.BigDecimal;
import java.util.Objects;
import java.util.stream.Stream;

/**
 * The parts of what an imported cymbal costs, in US dollars. Null means "not known", which is not
 * the same as zero.
 *
 * @param price what eBay charged for the cymbal
 * @param shipping what eBay charged for the way to Laredo
 * @param salesTax the sales tax of Texas, charged by eBay
 * @param fee Estafeta's fee, with the delivery in Mexico
 * @param importTax the Mexican import tax, charged by Estafeta
 * @param iva on the fee, charged by Estafeta
 * @param other anything else, such as storage in Laredo or insurance. Mostly there is none
 */
public record ImportCosts(
    BigDecimal price,
    BigDecimal shipping,
    BigDecimal salesTax,
    BigDecimal fee,
    BigDecimal importTax,
    BigDecimal iva,
    BigDecimal other) {

  public static final String CURRENCY = "USD";

  public ImportCosts {
    price = dollars(price);
    shipping = dollars(shipping);
    salesTax = dollars(salesTax);
    fee = dollars(fee);
    importTax = dollars(importTax);
    iva = dollars(iva);
    other = dollars(other);
  }

  /** The payment to eBay, as far as it is known. */
  public BigDecimal toEbay() {
    return sum(price, shipping, salesTax);
  }

  /** The payment to Estafeta, or null while nothing of it is known. */
  public BigDecimal toEstafeta() {
    return sum(fee, importTax, iva, other);
  }

  public BigDecimal total() {
    return sum(price, shipping, salesTax, fee, importTax, iva, other);
  }

  /** Whether the total leaves nothing out. */
  public boolean complete() {
    return Stream.of(price, shipping, salesTax, fee, importTax, iva).noneMatch(Objects::isNull);
  }

  ImportCosts withCharges(Charges charges) {
    return new ImportCosts(
        price,
        shipping,
        salesTax,
        charges == null ? null : charges.fee(),
        charges == null ? null : charges.importTax(),
        charges == null ? null : charges.iva(),
        charges == null ? null : charges.other());
  }

  /** What Estafeta asks for. */
  public record Charges(BigDecimal fee, BigDecimal importTax, BigDecimal iva, BigDecimal other) {}

  private static BigDecimal sum(BigDecimal... parts) {
    return Stream.of(parts).filter(Objects::nonNull).reduce(BigDecimal::add).orElse(null);
  }

  private static BigDecimal dollars(BigDecimal amount) {
    return amount == null ? null : new Money(amount, CURRENCY).amount();
  }
}
