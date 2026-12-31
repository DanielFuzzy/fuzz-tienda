package com.cymbalvault.orders.presentation;

import com.cymbalvault.access.api.SignedInAccounts;
import com.cymbalvault.orders.application.CheckoutRefusedException;
import com.cymbalvault.orders.application.CheckoutService;
import com.cymbalvault.orders.application.OrderService;
import com.cymbalvault.orders.application.OrderViews.OrderView;
import java.security.Principal;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * Buying what is in one's own cart, and one's own orders. The browser says nothing about prices or
 * what is bought: all of it is looked up here.
 */
@RestController
class CheckoutController {

  record Started(String url) {}

  private final CheckoutService checkout;
  private final OrderService orders;
  private final SignedInAccounts accounts;

  CheckoutController(CheckoutService checkout, OrderService orders, SignedInAccounts accounts) {
    this.checkout = checkout;
    this.orders = orders;
    this.accounts = accounts;
  }

  @GetMapping("/api/me/checkout")
  CheckoutService.State state(Principal me) {
    return checkout.state(account(me));
  }

  /** Answers with the address of Stripe's page, where the customer pays. */
  @PostMapping("/api/me/checkout")
  Started start(Principal me) {
    return new Started(checkout.start(account(me)));
  }

  @DeleteMapping("/api/me/checkout")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void cancel(Principal me) {
    checkout.cancel(account(me));
  }

  @GetMapping("/api/me/orders")
  List<OrderView> orders(Principal me) {
    return orders.of(account(me));
  }

  @GetMapping("/api/me/orders/{id}")
  OrderView order(@PathVariable UUID id, Principal me) {
    return orders.ofAccount(account(me), id);
  }

  @ExceptionHandler
  ProblemDetail refused(CheckoutRefusedException exception) {
    ProblemDetail problem =
        ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, exception.getMessage());
    problem.setProperty("code", "cart_not_buyable");
    problem.setProperty("items", exception.items());
    return problem;
  }

  private UUID account(Principal me) {
    return accounts
        .idOf(me)
        .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
  }
}
