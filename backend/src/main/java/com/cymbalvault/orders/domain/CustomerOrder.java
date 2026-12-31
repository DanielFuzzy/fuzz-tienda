package com.cymbalvault.orders.domain;

import com.cymbalvault.shared.domain.Money;
import com.cymbalvault.shared.domain.RuleViolationException;
import com.cymbalvault.shared.domain.Text;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * A purchase in the shop. What was ordered and for how much never changes. A payment only goes
 * forward: once paid it stays paid, whatever arrives later.
 *
 * @param accountId null once the account is deleted
 * @param live false when it was made with test keys, so that no money moved
 * @param problem what the owner has to look at, or null
 */
public record CustomerOrder(
    UUID id,
    String number,
    UUID accountId,
    Contact contact,
    boolean live,
    List<OrderLine> lines,
    Amounts amounts,
    Payment payment,
    Problem problem,
    Checkout checkout,
    Delivery delivery,
    Shipment shipment,
    Instant createdAt,
    Instant paidAt) {

  public enum Problem {
    /** Stripe collected something else than was asked for. */
    AMOUNT_DIFFERS,
    /** It was paid after the cymbal had gone to somebody else. */
    CYMBAL_NOT_AVAILABLE
  }

  /**
   * @param email null while nobody has given one, and after the person asked to be forgotten
   * @param language es or en
   */
  public record Contact(String email, String name, String language) {}

  /**
   * @param shipping null while it is not known
   * @param tax null as long as nothing calculates it
   * @param total what is collected online
   */
  public record Amounts(Money subtotal, BigDecimal shipping, BigDecimal tax, Money total) {}

  /**
   * @param sessionId Stripe's id of its payment page, null until it exists
   * @param url the page itself
   * @param paymentIntentId Stripe's id of the payment
   */
  public record Checkout(String sessionId, String url, String paymentIntentId, Instant expiresAt) {}

  /** Where it goes, as entered on the payment page. Null values were not asked for. */
  public record Delivery(String name, String phone, List<String> address) {

    public static final Delivery UNKNOWN = new Delivery(null, null, List.of());

    public Delivery {
      address = List.copyOf(address);
    }
  }

  public record Shipment(String carrier, String tracking, String trackingUrl, Instant shippedAt) {}

  public CustomerOrder {
    lines = List.copyOf(lines);
  }

  /** Adds up what is bought. All of it must be in one currency. */
  public static CustomerOrder start(
      UUID id,
      String number,
      UUID accountId,
      Contact contact,
      boolean live,
      List<OrderLine> lines,
      Instant now,
      Instant expiresAt) {
    if (lines.isEmpty()) {
      throw new RuleViolationException("cart_empty", "The cart is empty");
    }
    Set<String> currencies =
        lines.stream().map(each -> each.price().currency()).collect(Collectors.toSet());
    if (currencies.size() > 1) {
      throw new RuleViolationException(
          "currencies_mixed",
          "The cymbals in the cart have prices in different currencies. Buy them separately");
    }
    Money sum =
        new Money(
            lines.stream()
                .map(each -> each.price().amount())
                .reduce(BigDecimal.ZERO, BigDecimal::add),
            currencies.iterator().next());
    return new CustomerOrder(
        id,
        number,
        accountId,
        contact,
        live,
        lines,
        new Amounts(sum, null, null, sum),
        Payment.STARTING,
        null,
        new Checkout(null, null, null, expiresAt),
        Delivery.UNKNOWN,
        null,
        now,
        null);
  }

  public Set<UUID> cymbalIds() {
    return lines.stream().map(OrderLine::cymbalId).collect(Collectors.toSet());
  }

  public boolean holds(List<UUID> cymbals) {
    return cymbalIds().equals(new HashSet<>(cymbals));
  }

  public CustomerOrder opened(String sessionId, String url) {
    return with(
        Payment.OPEN, problem, new Checkout(sessionId, url, null, checkout.expiresAt()), paidAt);
  }

  public CustomerOrder processing(String sessionId) {
    return with(
        Payment.PROCESSING,
        problem,
        new Checkout(sessionId, null, checkout.paymentIntentId(), checkout.expiresAt()),
        null);
  }

  /** Also from failed or expired: the money is there, so that is what counts. */
  public CustomerOrder paid(String sessionId, String paymentIntentId, Instant now) {
    return with(
        Payment.PAID,
        null,
        new Checkout(sessionId, null, paymentIntentId, checkout.expiresAt()),
        now);
  }

  public CustomerOrder failed() {
    return closed(Payment.FAILED);
  }

  public CustomerOrder expired() {
    return closed(Payment.EXPIRED);
  }

  public CustomerOrder flagged(Problem found) {
    return with(payment, found, checkout, paidAt);
  }

  /** What the customer entered on the payment page. The account's own email and name win. */
  public CustomerOrder told(Contact entered, Delivery entry) {
    return new CustomerOrder(
        id,
        number,
        accountId,
        new Contact(
            contact.email() == null ? entered.email() : contact.email(),
            contact.name() == null ? entered.name() : contact.name(),
            contact.language()),
        live,
        lines,
        amounts,
        payment,
        problem,
        checkout,
        entry.address().isEmpty() ? delivery : entry,
        shipment,
        createdAt,
        paidAt);
  }

  public CustomerOrder shipped(String carrier, String tracking, String url, Instant now) {
    if (payment != Payment.PAID) {
      throw new RuleViolationException("order_not_paid", "Only a paid order can be shipped");
    }
    if (shipment != null) {
      throw new RuleViolationException("order_already_shipped", "This order is already shipped");
    }
    return new CustomerOrder(
        id,
        number,
        accountId,
        contact,
        live,
        lines,
        amounts,
        payment,
        problem,
        checkout,
        delivery,
        new Shipment(
            Text.optional(carrier, "Carrier", 100),
            Text.optional(tracking, "Tracking number", 100),
            Text.webAddress(url, "The tracking address"),
            now),
        createdAt,
        paidAt);
  }

  private CustomerOrder closed(Payment end) {
    CustomerOrder closed =
        with(
            end,
            problem,
            new Checkout(
                checkout.sessionId(), null, checkout.paymentIntentId(), checkout.expiresAt()),
            null);
    // Nothing was bought, so nothing has to be kept about somebody who has left.
    return accountId == null ? closed.anonymous() : closed;
  }

  private CustomerOrder anonymous() {
    return new CustomerOrder(
        id,
        number,
        null,
        new Contact(null, null, contact.language()),
        live,
        lines,
        amounts,
        payment,
        problem,
        checkout,
        Delivery.UNKNOWN,
        shipment,
        createdAt,
        paidAt);
  }

  private CustomerOrder with(Payment next, Problem found, Checkout page, Instant paid) {
    return new CustomerOrder(
        id, number, accountId, contact, live, lines, amounts, next, found, page, delivery, shipment,
        createdAt, paid);
  }
}
