package com.cymbalvault.orders.application;

import com.cymbalvault.email.api.ShopEmail;
import com.cymbalvault.email.api.ShopEmails;
import com.cymbalvault.orders.application.OrderViews.AdminOrder;
import com.cymbalvault.orders.application.OrderViews.AdminOrders;
import com.cymbalvault.orders.application.OrderViews.OrderView;
import com.cymbalvault.orders.domain.CustomerOrder;
import com.cymbalvault.orders.domain.Orders;
import com.cymbalvault.orders.domain.Payment;
import com.cymbalvault.shared.domain.NotFoundException;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;

/** Orders as customers and admins see them. */
@Service
public class OrderService {

  private final Orders orders;
  private final OrderBook book;
  private final PaymentGateway gateway;
  private final ShopEmails emails;

  OrderService(Orders orders, OrderBook book, PaymentGateway gateway, ShopEmails emails) {
    this.orders = orders;
    this.book = book;
    this.gateway = gateway;
    this.emails = emails;
  }

  /** Without those that never got past the payment page. */
  public List<OrderView> of(UUID accountId) {
    return orders.of(accountId).stream()
        .filter(each -> each.payment() == Payment.PAID || each.payment() == Payment.PROCESSING)
        .map(OrderView::of)
        .toList();
  }

  /** The same answer for somebody else's order as for one that doesn't exist. */
  public OrderView ofAccount(UUID accountId, UUID id) {
    return orders
        .find(id)
        .filter(each -> accountId.equals(each.accountId()))
        .map(OrderView::of)
        .orElseThrow(OrderService::missing);
  }

  public AdminOrders all() {
    return new AdminOrders(
        gateway.mode(),
        emails.on(ShopEmail.Kind.ORDER),
        orders.all().stream().map(AdminOrder::of).toList());
  }

  public AdminOrder one(UUID id) {
    CustomerOrder order = orders.find(id).orElseThrow(OrderService::missing);
    return AdminOrder.of(order);
  }

  public void ship(UUID id, String carrier, String tracking, String trackingUrl) {
    book.ship(id, carrier, tracking, trackingUrl);
  }

  public void forget(UUID accountId) {
    book.forget(accountId);
  }

  static NotFoundException missing() {
    return new NotFoundException("order_not_found", "Order not found");
  }
}
