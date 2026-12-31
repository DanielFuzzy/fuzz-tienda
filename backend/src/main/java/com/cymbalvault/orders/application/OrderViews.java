package com.cymbalvault.orders.application;

import com.cymbalvault.orders.application.PaymentGateway.Mode;
import com.cymbalvault.orders.domain.CustomerOrder;
import com.cymbalvault.orders.domain.CustomerOrder.Contact;
import com.cymbalvault.orders.domain.CustomerOrder.Delivery;
import com.cymbalvault.orders.domain.CustomerOrder.Dispute;
import com.cymbalvault.orders.domain.CustomerOrder.Problem;
import com.cymbalvault.orders.domain.CustomerOrder.Shipment;
import com.cymbalvault.orders.domain.OrderLine;
import com.cymbalvault.orders.domain.Payment;
import com.cymbalvault.shared.domain.Money;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class OrderViews {

  /** What becomes of the order itself. It follows from the payment and the shipment. */
  public enum Status {
    /** Waits for the payment. */
    PENDING,
    CONFIRMED,
    SHIPPED,
    /** Paid, and all of it went back. */
    REFUNDED,
    /** Never paid. */
    CLOSED
  }

  /**
   * What the customer sees.
   *
   * @param shipping null while it is not known
   * @param tax null as long as none was calculated
   * @param total what is collected online
   * @param refunded what went back of it, null without any
   * @param address empty when none was asked for
   */
  public record OrderView(
      UUID id,
      String number,
      boolean test,
      Status status,
      Payment payment,
      Instant createdAt,
      Instant paidAt,
      List<OrderLine> lines,
      Money subtotal,
      BigDecimal shipping,
      BigDecimal tax,
      Money total,
      BigDecimal refunded,
      List<String> address,
      Shipment shipment) {

    static OrderView of(CustomerOrder order) {
      return new OrderView(
          order.id(),
          order.number(),
          !order.live(),
          status(order),
          order.payment(),
          order.createdAt(),
          order.paidAt(),
          order.lines(),
          order.amounts().subtotal(),
          order.amounts().shipping(),
          order.amounts().tax(),
          order.amounts().total(),
          order.returns().refunded().signum() == 0 ? null : order.returns().refunded(),
          order.delivery().address(),
          order.shipment());
    }

    private static Status status(CustomerOrder order) {
      if (order.refundedInFull()) {
        return Status.REFUNDED;
      }
      if (order.payment() == Payment.PAID) {
        return order.shipment() == null ? Status.CONFIRMED : Status.SHIPPED;
      }
      return order.payment().undecided() ? Status.PENDING : Status.CLOSED;
    }
  }

  /**
   * What only admins see.
   *
   * @param dispute whether the customer's bank took the payment back, null if it never did
   * @param paymentId Stripe's id, to find the payment there
   */
  public record AdminOrder(
      OrderView order,
      Contact contact,
      Delivery delivery,
      Problem problem,
      Dispute dispute,
      String paymentId) {

    static AdminOrder of(CustomerOrder order) {
      return new AdminOrder(
          OrderView.of(order),
          order.contact(),
          order.delivery(),
          order.problem(),
          order.returns().dispute(),
          order.checkout().paymentIntentId());
    }
  }

  /**
   * @param emails whether emails about orders go out
   */
  public record AdminOrders(Mode mode, boolean emails, List<AdminOrder> orders) {}

  private OrderViews() {}
}
