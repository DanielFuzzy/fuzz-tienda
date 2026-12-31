package com.cymbalvault.orders.application;

import com.cymbalvault.access.api.AccountDirectory;
import com.cymbalvault.bargaining.api.AgreedPrices;
import com.cymbalvault.orders.application.CheckoutRefusedException.Reason;
import com.cymbalvault.orders.application.CheckoutService.OwnPrice;
import com.cymbalvault.orders.application.PaymentGateway.Event;
import com.cymbalvault.orders.application.PaymentGateway.Mode;
import com.cymbalvault.orders.application.PaymentGateway.Session;
import com.cymbalvault.orders.domain.CustomerOrder;
import com.cymbalvault.orders.domain.CustomerOrder.Contact;
import com.cymbalvault.orders.domain.CustomerOrder.Problem;
import com.cymbalvault.orders.domain.CustomerOrder.Returns;
import com.cymbalvault.orders.domain.NoticeKind;
import com.cymbalvault.orders.domain.OrderLine;
import com.cymbalvault.orders.domain.Orders;
import com.cymbalvault.orders.domain.Payment;
import com.cymbalvault.sales.api.CheckoutHolds;
import com.cymbalvault.shared.application.Outbox;
import com.cymbalvault.shared.domain.Money;
import com.cymbalvault.shared.domain.NotFoundException;
import com.cymbalvault.shared.domain.RuleViolationException;
import com.cymbalvault.shopping.api.Carts;
import com.cymbalvault.showroom.api.ShopItems;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Every change of an order, each in one transaction with the cymbals it holds, the cart and the
 * emails that follow. It never talks to the payment gateway, so no transaction waits for it.
 */
@Service
@Transactional
class OrderBook {

  private static final Logger log = LoggerFactory.getLogger(OrderBook.class);

  /** How long somebody can take to pay. Stripe allows no less than 30 minutes. */
  static final Duration OPEN_FOR = Duration.ofHours(1);

  /** The page of an order can only be asked for while Stripe still accepts its end. */
  private static final Duration STRIPE_NEEDS = Duration.ofMinutes(31);

  private static final Duration LEFT_TO_PAY = Duration.ofMinutes(2);

  /** Without letters and digits that look alike. */
  private static final String SIGNS = "23456789ABCDEFGHJKMNPQRSTUVWXYZ";

  private final Orders orders;
  private final Carts carts;
  private final ShopItems shop;
  private final CheckoutHolds holds;
  private final AccountDirectory people;
  private final AgreedPrices agreements;
  private final Outbox outbox;
  private final Clock clock;
  private final SecureRandom random = new SecureRandom();

  OrderBook(
      Orders orders,
      Carts carts,
      ShopItems shop,
      CheckoutHolds holds,
      AccountDirectory people,
      AgreedPrices agreements,
      Outbox outbox,
      Clock clock) {
    this.orders = orders;
    this.carts = carts;
    this.shop = shop;
    this.holds = holds;
    this.people = people;
    this.agreements = agreements;
    this.outbox = outbox;
    this.clock = clock;
  }

  /**
   * @param inTheWay whether it has to be closed first, because the cart is another one by now or
   *     its time is almost over
   */
  record Prepared(CustomerOrder order, boolean inTheWay) {}

  /** The order for what is in the cart now: the one that is already open, or a new one. */
  Prepared prepare(UUID accountId, Mode mode) {
    orders.lockAccount(accountId);
    List<UUID> cart = carts.of(accountId);
    CustomerOrder open = orders.payableOf(accountId).orElse(null);
    if (open != null) {
      return new Prepared(open, !open.holds(cart) || !payableLongEnough(open));
    }
    if (cart.isEmpty()) {
      throw new RuleViolationException("cart_empty", "The cart is empty");
    }
    AccountDirectory.Person person =
        people
            .person(accountId)
            .orElseThrow(() -> new NotFoundException("account_not_found", "Account not found"));
    Instant now = clock.instant();
    Instant until = now.plus(OPEN_FOR);
    CustomerOrder order =
        CustomerOrder.start(
            UUID.randomUUID(),
            number(),
            accountId,
            new Contact(
                person.email().isBlank() ? null : person.email(), person.name(), person.language()),
            mode == Mode.LIVE,
            lines(accountId, cart),
            now,
            until);
    Set<UUID> taken = holds.hold(order.id(), order.cymbalIds(), until);
    if (!taken.isEmpty()) {
      throw new CheckoutRefusedException(
          order.lines().stream()
              .filter(each -> taken.contains(each.cymbalId()))
              .map(each -> refused(each.cymbalId(), each.name(), Reason.NOT_AVAILABLE))
              .toList());
    }
    orders.add(order);
    return new Prepared(order, false);
  }

  /**
   * @return false when the order was closed in the meantime, so that nobody may pay on this page
   */
  boolean opened(UUID id, Session session) {
    CustomerOrder order = require(id);
    if (order.payment() == Payment.STARTING) {
      orders.save(order.opened(session.id(), session.url()));
      return true;
    }
    return session.id().equals(order.checkout().sessionId()) && order.payment().undecided();
  }

  /** The payment page never came to be, so nobody can pay. The cart stays as it is. */
  void abandon(UUID id) {
    CustomerOrder order = require(id);
    if (order.payment() == Payment.STARTING) {
      orders.save(order.failed());
      holds.release(id);
    }
  }

  /** A trial that can't be asked about any more. There was never any money in it. */
  void dropTrial(UUID id) {
    CustomerOrder order = require(id);
    if (!order.live()) {
      close(order, false);
    }
  }

  /** An announcement of the gateway. It repeats them, and each counts once. */
  void receive(Event event) {
    if (orders.firstTime(event.id(), event.type(), clock.instant())) {
      settle(event.session());
    }
  }

  /** Brings an order to where its payment stands. Doing so again changes nothing. */
  void settle(Session session) {
    CustomerOrder order =
        session.orderId() == null ? null : orders.findAndLock(session.orderId()).orElse(null);
    if (order == null) {
      log.info("A payment page of Stripe belongs to no order here, so it is ignored");
      return;
    }
    String known = order.checkout().sessionId();
    if (known != null && !known.equals(session.id())) {
      log.warn("Order {} has another payment page than the one announced", order.number());
      return;
    }
    switch (session.outcome()) {
      case OPEN -> {
        // Nothing has happened yet.
      }
      case PAID -> pay(order, session);
      case WAITING -> {
        if (order.payment().payable()) {
          orders.save(
              order
                  .processing(session.id())
                  .taxed(session.tax())
                  .told(session.contact(), session.delivery()));
          notify(order, NoticeKind.PLACED_UNPAID);
        }
      }
      case FAILED, EXPIRED -> close(order, session.outcome() == PaymentGateway.Outcome.FAILED);
    }
  }

  /** The cymbals stay sold: only the owner knows whether they come back. */
  void returned(UUID id, Event event, Returns found) {
    if (!orders.firstTime(event.id(), event.type(), clock.instant())) {
      return;
    }
    CustomerOrder before = require(id);
    CustomerOrder now = before.returned(found);
    orders.save(now);
    // The email says that the order won't be sent, which is wrong for one that came back.
    if (now.refundedInFull() && !before.refundedInFull() && now.shipment() == null) {
      notify(now, NoticeKind.REFUNDED);
    }
  }

  private void pay(CustomerOrder order, Session session) {
    if (order.payment() == Payment.PAID) {
      return;
    }
    if (!order.amounts().total().equals(session.collected())) {
      // Should never happen. The cymbals stay reserved until the owner has looked at it.
      log.error("Stripe collected another amount than order {} asked for", order.number());
      orders.save(order.flagged(Problem.AMOUNT_DIFFERS).charged(session.paymentId()));
      return;
    }
    Map<UUID, Money> prices =
        order.lines().stream().collect(Collectors.toMap(OrderLine::cymbalId, OrderLine::price));
    Set<UUID> impossible = holds.sell(order.id(), prices, "Order " + order.number());
    CustomerOrder paid =
        order
            .paid(session.id(), session.paymentId(), clock.instant())
            .taxed(session.tax())
            .told(session.contact(), session.delivery());
    if (!impossible.isEmpty()) {
      log.error("Order {} was paid, but not all of it is available any more", order.number());
      paid = paid.flagged(Problem.CYMBAL_NOT_AVAILABLE);
    }
    orders.save(paid);
    if (order.accountId() != null) {
      carts.remove(order.accountId(), order.cymbalIds());
      agreements.bought(order.accountId(), order.cymbalIds());
    }
    notify(
        order,
        order.payment() == Payment.PROCESSING ? NoticeKind.PAID_LATER : NoticeKind.PLACED_PAID);
    notify(order, NoticeKind.NEW_ORDER);
  }

  private void close(CustomerOrder order, boolean failed) {
    if (!order.payment().undecided()) {
      return;
    }
    orders.save(failed ? order.failed() : order.expired());
    holds.release(order.id());
    // Whoever never got past the payment page expects no email.
    if (order.payment() == Payment.PROCESSING && order.accountId() != null) {
      notify(order, NoticeKind.NOT_PAID);
    }
  }

  void ship(UUID id, String carrier, String tracking, String url) {
    CustomerOrder order = require(id);
    orders.save(order.shipped(carrier, tracking, url, clock.instant()));
    notify(order, NoticeKind.SHIPPED);
  }

  /** Where this account pays something else than the shop shows. */
  List<OwnPrice> ownPrices(UUID accountId) {
    CustomerOrder open = orders.payableOf(accountId).orElse(null);
    List<OwnPrice> prices = new ArrayList<>();
    if (open != null) {
      open.lines().forEach(each -> prices.add(new OwnPrice(each.cymbalId(), each.price(), false)));
    }
    for (ShopItems.Item item : shop.find(carts.of(accountId)).values()) {
      if (item.available()) {
        agreedPrice(accountId, item)
            .ifPresent(price -> prices.add(new OwnPrice(item.cymbalId(), price, true)));
      }
    }
    return prices;
  }

  void forget(UUID accountId) {
    orders.forget(accountId);
  }

  List<UUID> overdue(int most) {
    Instant now = clock.instant();
    List<UUID> found = orders.overdue(now, most);
    found.forEach(each -> orders.checked(each, now));
    return found;
  }

  private void notify(CustomerOrder order, NoticeKind kind) {
    orders
        .addNotice(order.id(), kind, clock.instant())
        .ifPresent(notice -> outbox.add(OrderNotices.TOPIC, notice));
  }

  private boolean payableLongEnough(CustomerOrder order) {
    Duration needed = order.payment() == Payment.STARTING ? STRIPE_NEEDS : LEFT_TO_PAY;
    return order.checkout().expiresAt().isAfter(clock.instant().plus(needed));
  }

  /** What the shop and this client agreed on, unless it asks for less by now. */
  private Optional<Money> agreedPrice(UUID accountId, ShopItems.Item item) {
    return agreements
        .agreedFor(accountId, item.cymbalId())
        .map(each -> new Money(each.price().stripTrailingZeros(), each.currency()))
        .filter(each ->
            item.price() == null
                || !item.price().currency().equals(each.currency())
                || item.price().amount().compareTo(each.amount()) > 0);
  }

  /** All that is in the cart, or a refusal that names what is in the way. */
  private List<OrderLine> lines(UUID accountId, List<UUID> cart) {
    Map<UUID, ShopItems.Item> items = shop.find(cart);
    List<OrderLine> lines = new ArrayList<>();
    List<CheckoutRefusedException.Item> refused = new ArrayList<>();
    for (UUID id : cart) {
      ShopItems.Item item = items.get(id);
      if (item == null || !item.available()) {
        refused.add(refused(id, item == null ? null : item.name(), Reason.NOT_AVAILABLE));
        continue;
      }
      Money price = agreedPrice(accountId, item).orElse(item.price());
      if (price == null || price.amount().signum() == 0) {
        refused.add(refused(id, item.name(), Reason.NO_PRICE));
      } else {
        lines.add(new OrderLine(id, item.name(), price, item.photoId()));
      }
    }
    if (!refused.isEmpty()) {
      throw new CheckoutRefusedException(refused);
    }
    return lines;
  }

  private static CheckoutRefusedException.Item refused(UUID id, String name, Reason reason) {
    return new CheckoutRefusedException.Item(id, name, reason);
  }

  private CustomerOrder require(UUID id) {
    return orders.findAndLock(id).orElseThrow(OrderService::missing);
  }

  /** Easy to read out, and it doesn't tell how many orders there are. */
  private String number() {
    return random
        .ints(8, 0, SIGNS.length())
        .mapToObj(each -> String.valueOf(SIGNS.charAt(each)))
        .collect(Collectors.joining("", "FT-", ""));
  }
}
