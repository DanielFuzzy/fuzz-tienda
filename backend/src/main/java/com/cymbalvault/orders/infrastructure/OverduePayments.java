package com.cymbalvault.orders.infrastructure;

import com.cymbalvault.orders.application.CheckoutService;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** So that a lost announcement neither hides a payment nor keeps a cymbal reserved for good. */
@Component
class OverduePayments {

  private final CheckoutService checkout;

  OverduePayments(CheckoutService checkout) {
    this.checkout = checkout;
  }

  @Scheduled(initialDelay = 30_000, fixedDelay = 60_000)
  void check() {
    checkout.checkOverdue();
  }
}
