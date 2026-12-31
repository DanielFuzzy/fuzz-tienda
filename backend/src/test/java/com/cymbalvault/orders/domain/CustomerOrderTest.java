package com.cymbalvault.orders.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cymbalvault.orders.domain.CustomerOrder.Contact;
import com.cymbalvault.orders.domain.CustomerOrder.Delivery;
import com.cymbalvault.shared.domain.Money;
import com.cymbalvault.shared.domain.RuleViolationException;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class CustomerOrderTest {

  private static final Instant NOW = Instant.parse("2027-01-02T10:00:00Z");

  @Test
  void addsUpWithinOneCurrencyAndLeavesShippingOpen() {
    CustomerOrder order = order(line("1200.50", "MXN"), line("0.50", "MXN"));
    assertThat(order.amounts().total()).isEqualTo(money("1201", "MXN"));
    assertThat(order.amounts().shipping()).isNull();
    assertThat(order.amounts().tax()).isNull();
  }

  @Test
  void neverMixesCurrencies() {
    refused("currencies_mixed", () -> order(line("10", "MXN"), line("10", "USD")));
    refused("cart_empty", CustomerOrderTest::order);
  }

  @Test
  void onlyAPaidOrderIsShippedAndOnlyOnce() {
    CustomerOrder order = order(line("10", "MXN"));
    refused("order_not_paid", () -> order.shipped("DHL", "1", null, NOW));
    CustomerOrder paid = order.paid("cs_1", "pi_1", NOW);
    refused("listing_url_invalid", () -> paid.shipped("DHL", "1", "javascript:alert(1)", NOW));
    CustomerOrder shipped = paid.shipped(" DHL ", "", "https://dhl.test/1", NOW);
    assertThat(shipped.shipment().carrier()).isEqualTo("DHL");
    assertThat(shipped.shipment().tracking()).isNull();
    refused("order_already_shipped", () -> shipped.shipped("DHL", "2", null, NOW));
  }

  @Test
  void theAccountsOwnEmailWinsOverTheOneTyped() {
    Contact typed = new Contact("typed@example.com", "Typed", null);
    CustomerOrder told = order(line("10", "MXN")).told(typed, Delivery.UNKNOWN);
    assertThat(told.contact()).isEqualTo(new Contact("ana@example.com", "Typed", "es"));
  }

  private static void refused(String code, Runnable action) {
    assertThatThrownBy(action::run)
        .isInstanceOfSatisfying(
            RuleViolationException.class, each -> assertThat(each.code()).isEqualTo(code));
  }

  private static CustomerOrder order(OrderLine... lines) {
    return CustomerOrder.start(
        UUID.randomUUID(),
        "FT-22222222",
        UUID.randomUUID(),
        new Contact("ana@example.com", null, "es"),
        true,
        List.of(lines),
        NOW,
        NOW.plusSeconds(3600));
  }

  private static OrderLine line(String price, String currency) {
    return new OrderLine(UUID.randomUUID(), "Ride", money(price, currency), null);
  }

  private static Money money(String amount, String currency) {
    return new Money(new BigDecimal(amount), currency);
  }
}
