package com.cymbalvault.shopping.infrastructure;

import com.cymbalvault.access.api.AccountDeleted;
import com.cymbalvault.shopping.application.ShoppingService;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * A deleted account leaves no favorites or cart behind. Runs in the transaction that deletes it.
 */
@Component
class DeletedAccountListener {

  private final ShoppingService shopping;

  DeletedAccountListener(ShoppingService shopping) {
    this.shopping = shopping;
  }

  @EventListener
  void on(AccountDeleted event) {
    shopping.forget(event.accountId());
  }
}
