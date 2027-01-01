package com.cymbalvault.orders.application;

import com.cymbalvault.access.api.AccountDirectory;
import com.cymbalvault.orders.application.OrderBook.Prepared;
import com.cymbalvault.orders.application.PaymentGateway.Event;
import com.cymbalvault.orders.application.PaymentGateway.Mode;
import com.cymbalvault.orders.application.PaymentGateway.Outcome;
import com.cymbalvault.orders.application.PaymentGateway.Session;
import com.cymbalvault.orders.application.PaymentGateway.UnavailableException;
import com.cymbalvault.orders.application.PaymentGateway.UntrustedEventException;
import com.cymbalvault.orders.domain.CustomerOrder;
import com.cymbalvault.orders.domain.Orders;
import com.cymbalvault.shared.domain.ConflictException;
import com.cymbalvault.shared.domain.Money;
import com.cymbalvault.shared.domain.RuleViolationException;
import java.time.Clock;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/** Takes a cart to the payment page. Between two transactions it talks to the payment gateway. */
@Service
public class CheckoutService {

  private static final Logger log = LoggerFactory.getLogger(CheckoutService.class);
  private static final int CHECKED_AT_ONCE = 20;

  private final OrderBook book;
  private final Orders orders;
  private final AccountDirectory people;
  private final PaymentGateway gateway;
  private final Clock clock;

  CheckoutService(
      OrderBook book, Orders orders, AccountDirectory people, PaymentGateway gateway, Clock clock) {
    this.book = book;
    this.orders = orders;
    this.people = people;
    this.gateway = gateway;
    this.clock = clock;
  }

  /**
   * @param available whether this account can pay online now
   * @param test whether it would only be a trial without money
   * @param asksForAddress whether the payment page asks where the order goes
   * @param taxIncluded whether the payment page shows the tax that the prices include
   * @param openCymbals what a payment page is open for already, empty without one
   * @param ownPrices what this account pays for cymbals of its cart where the shop shows others
   *     something else
   */
  public record State(
      boolean available,
      boolean test,
      boolean asksForAddress,
      boolean taxIncluded,
      Set<UUID> openCymbals,
      List<OwnPrice> ownPrices) {}

  /**
   * @param agreed whether an offer of the client led to it. Otherwise a payment is open at it
   */
  public record OwnPrice(UUID cymbalId, Money price, boolean agreed) {}

  public State state(UUID accountId) {
    return new State(
        availableTo(accountId),
        gateway.mode() == Mode.TEST,
        gateway.asksForAddress(),
        gateway.calculatesTax(),
        orders.payableOf(accountId).map(CustomerOrder::cymbalIds).orElse(Set.of()),
        book.ownPrices(accountId));
  }

  /**
   * A second try goes on with the same order, as long as the cart is the same.
   *
   * @return the address of the payment page
   */
  public String start(UUID accountId) {
    requireAvailable(accountId);
    Prepared prepared = book.prepare(accountId, gateway.mode());
    if (prepared.inTheWay()) {
      close(prepared.order());
      prepared = book.prepare(accountId, gateway.mode());
      if (prepared.inTheWay()) {
        throw changing();
      }
    }
    CustomerOrder order = prepared.order();
    return order.checkout().url() != null ? order.checkout().url() : open(order);
  }

  /** The customer doesn't want to pay after all, so that others can have the cymbals. */
  public void cancel(UUID accountId) {
    orders.payableOf(accountId).ifPresent(this::close);
  }

  /** What the gateway announces. Nothing else says that an order is paid. */
  public void receive(byte[] body, String signature) throws UntrustedEventException {
    Event event = gateway.read(body, signature).orElse(null);
    if (event == null) {
      return;
    }
    if (event.session() != null) {
      book.receive(event);
      return;
    }
    CustomerOrder order =
        event.paymentId() == null ? null : orders.ofPayment(event.paymentId()).orElse(null);
    if (order == null) {
      log.info("Money goes back from a payment that belongs to no order here, so it is ignored");
      return;
    }
    // If Stripe doesn't answer, this fails, and Stripe announces it again later.
    book.returned(order.id(), event, gateway.returnsOf(event.paymentId(), clock.instant()));
  }

  public boolean on() {
    return gateway.mode() != Mode.OFF;
  }

  /** Asks about payments that should be decided by now, in case an announcement got lost. */
  public void checkOverdue() {
    for (UUID id : book.overdue(CHECKED_AT_ONCE)) {
      CustomerOrder order = orders.find(id).orElseThrow();
      try {
        String session = order.checkout().sessionId();
        if (session == null) {
          book.abandon(id);
        } else if (!reachable(order)) {
          if (order.live()) {
            log.warn("Order {} waits for the live keys of Stripe", order.number());
          }
          book.dropTrial(id);
        } else {
          Session now = gateway.find(session);
          book.settle(now.outcome() == Outcome.OPEN ? gateway.close(session) : now);
        }
      } catch (RuntimeException exception) {
        log.warn("Order {} could not be checked, so it is tried again", order.number(), exception);
      }
    }
  }

  private String open(CustomerOrder order) {
    Session session;
    try {
      session = gateway.open(order);
    } catch (UnavailableException exception) {
      log.warn("No payment page for order {}: {}", order.number(), exception.getMessage());
      book.abandon(order.id());
      throw unavailable();
    }
    if (!book.opened(order.id(), session)) {
      gateway.close(session.id());
      throw changing();
    }
    return session.url();
  }

  /** Only once the gateway has confirmed it can the cymbals go to somebody else. */
  private void close(CustomerOrder order) {
    String sessionId = order.checkout().sessionId();
    if (sessionId == null) {
      book.abandon(order.id());
      return;
    }
    if (!reachable(order)) {
      if (order.live()) {
        throw unavailable();
      }
      book.dropTrial(order.id());
      return;
    }
    Session session;
    try {
      session = gateway.close(sessionId);
    } catch (UnavailableException exception) {
      log.warn("Payment page of order {} stays: {}", order.number(), exception.getMessage());
      throw unavailable();
    }
    book.settle(session);
    if (session.outcome() == Outcome.PAID || session.outcome() == Outcome.WAITING) {
      throw new ConflictException(
          "order_already_placed", "You have just paid for this order. See it under My orders");
    }
  }

  /** Test keys know nothing of live payments, and the other way round. */
  private boolean reachable(CustomerOrder order) {
    return switch (gateway.mode()) {
      case OFF -> false;
      case TEST -> !order.live();
      case LIVE, LIVE_NOT_APPROVED -> order.live();
    };
  }

  private void requireAvailable(UUID accountId) {
    if (!availableTo(accountId)) {
      throw new RuleViolationException("checkout_off", "Paying online is not available yet");
    }
  }

  /** With test keys, any made-up card "pays". Customers must not get a cymbal for that. */
  private boolean availableTo(UUID accountId) {
    return switch (gateway.mode()) {
      case LIVE -> true;
      case TEST -> people.person(accountId).filter(AccountDirectory.Person::admin).isPresent();
      case OFF, LIVE_NOT_APPROVED -> false;
    };
  }

  private static ConflictException unavailable() {
    return new ConflictException(
        "payment_unavailable", "The payment page can't be reached right now. Try again soon");
  }

  private static ConflictException changing() {
    return new ConflictException(
        "checkout_changed", "Your cart is being changed somewhere else. Try again");
  }
}
