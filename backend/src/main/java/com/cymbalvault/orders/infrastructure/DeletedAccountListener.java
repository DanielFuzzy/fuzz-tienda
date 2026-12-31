package com.cymbalvault.orders.infrastructure;

import com.cymbalvault.access.api.AccountDeleted;
import com.cymbalvault.orders.application.OrderService;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/** What was bought stays on record, but no longer belongs to an account. */
@Component("ordersDeletedAccountListener")
class DeletedAccountListener {

  private final OrderService orders;

  DeletedAccountListener(OrderService orders) {
    this.orders = orders;
  }

  @EventListener
  void on(AccountDeleted event) {
    orders.forget(event.accountId());
  }
}
