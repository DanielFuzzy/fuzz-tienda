package com.cymbalvault.orders.application;

import com.cymbalvault.email.api.ShopEmail;
import com.cymbalvault.email.api.ShopEmail.Recipient;
import com.cymbalvault.email.api.ShopEmails;
import com.cymbalvault.orders.domain.CustomerOrder;
import com.cymbalvault.orders.domain.CustomerOrder.Shipment;
import com.cymbalvault.orders.domain.NoticeKind;
import com.cymbalvault.orders.domain.Orders;
import com.cymbalvault.orders.domain.Orders.Notice;
import com.cymbalvault.orders.domain.Payment;
import com.cymbalvault.shared.application.OutboxHandler;
import java.time.Clock;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Sends the emails about orders. They are kept with the change they tell about, so none is lost
 * when the application stops, and each is marked once it went out.
 */
@Component
class OrderNotices implements OutboxHandler {

  static final String TOPIC = "orders.notice";

  private static final Logger log = LoggerFactory.getLogger(OrderNotices.class);

  private final Orders orders;
  private final ShopEmails emails;
  private final String publicUrl;
  private final Clock clock;

  OrderNotices(
      Orders orders,
      ShopEmails emails,
      @Value("${cymbal-vault.public-url}") String publicUrl,
      Clock clock) {
    this.orders = orders;
    this.emails = emails;
    this.publicUrl = publicUrl.replaceAll("/+$", "");
    this.clock = clock;
  }

  @Override
  public String topic() {
    return TOPIC;
  }

  @Override
  public Queue queue() {
    return Queue.WAITING;
  }

  @Override
  @Transactional
  public void handle(UUID noticeId) {
    Notice notice = orders.notice(noticeId).orElse(null);
    if (notice == null || notice.done()) {
      return;
    }
    CustomerOrder order = orders.find(notice.orderId()).orElseThrow();
    ShopEmail email = email(order, notice.kind());
    // While sending is off, this only writes a line to the log. That isn't tried again.
    boolean sent = email != null && emails.send(email);
    if (email != null && !sent && emails.on(ShopEmail.Kind.ORDER)) {
      throw new IllegalStateException("The email " + notice.kind() + " did not go out");
    }
    orders.noticeDone(noticeId, clock.instant());
  }

  @Override
  public void giveUp(UUID noticeId) {
    log.error("An email about an order could not be sent, see orders.notice {}", noticeId);
  }

  /** Null when there is nobody to write to, or it is no longer true. */
  private ShopEmail email(CustomerOrder order, NoticeKind kind) {
    if (kind == NoticeKind.NEW_ORDER) {
      String inbox = emails.shopInbox();
      return inbox == null || inbox.isBlank()
          ? null
          : new ShopEmail.NewOrder(
              new Recipient(inbox, "", "es"),
              content(order, "/orders/" + order.id()),
              customer(order),
              publicUrl + "/orders/" + order.id());
    }
    if (order.contact().email() == null) {
      return null;
    }
    Recipient to = customer(order);
    ShopEmail.Order content =
        content(order, order.accountId() == null ? null : "/catalogo/pedidos/" + order.id());
    return switch (kind) {
      case PLACED_PAID -> new ShopEmail.OrderPlaced(to, content, true);
      case PLACED_UNPAID ->
          order.payment() == Payment.PROCESSING
              ? new ShopEmail.OrderPlaced(to, content, false)
              : null;
      case PAID_LATER -> new ShopEmail.PaymentReceived(to, content);
      case SHIPPED -> {
        Shipment shipment = order.shipment();
        yield new ShopEmail.OrderShipped(
            to,
            content,
            orEmpty(shipment.carrier()),
            orEmpty(shipment.tracking()),
            orEmpty(shipment.trackingUrl()));
      }
      case NOT_PAID ->
          new ShopEmail.OrderCancelled(
              to,
              content,
              to.english() ? "The payment was not completed." : "El pago no se completó.",
              false);
      // A refund can still fail after it was announced.
      case REFUNDED ->
          order.refundedInFull() ? new ShopEmail.OrderCancelled(to, content, "", true) : null;
      case NEW_ORDER -> throw new IllegalStateException("Handled above");
    };
  }

  private static Recipient customer(CustomerOrder order) {
    return new Recipient(
        orEmpty(order.contact().email()),
        orEmpty(order.contact().name()),
        order.contact().language());
  }

  private ShopEmail.Order content(CustomerOrder order, String page) {
    List<ShopEmail.Line> lines =
        order.lines().stream()
            .map(each ->
                new ShopEmail.Line(
                    each.name(), each.price().amount(), ShopPictures.of(publicUrl, each)))
            .toList();
    return new ShopEmail.Order(
        order.number(),
        lines,
        order.amounts().shipping(),
        order.amounts().tax(),
        order.amounts().total().amount(),
        order.amounts().total().currency(),
        order.delivery().address(),
        page == null ? "" : publicUrl + page);
  }

  private static String orEmpty(String text) {
    return text == null ? "" : text;
  }
}
