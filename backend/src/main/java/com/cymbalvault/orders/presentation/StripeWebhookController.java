package com.cymbalvault.orders.presentation;

import com.cymbalvault.orders.application.CheckoutService;
import com.cymbalvault.orders.application.PaymentGateway.UntrustedEventException;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

/** Where Stripe announces payments. It has no session: its signature takes the place of one. */
@RestController
@Tag(name = "Orders")
class StripeWebhookController {

  private static final int MAX_BYTES = 1_048_576;

  private final CheckoutService checkout;

  StripeWebhookController(CheckoutService checkout) {
    this.checkout = checkout;
  }

  /** The body is read as it is, because the signature covers every byte. */
  @PostMapping("/api/payments/stripe/webhook")
  @Operation(summary = "For Stripe. Needs its signature")
  ResponseEntity<Void> announced(HttpServletRequest request) throws IOException {
    if (!checkout.on()) {
      return ResponseEntity.notFound().build();
    }
    byte[] body = request.getInputStream().readNBytes(MAX_BYTES + 1);
    if (body.length > MAX_BYTES) {
      return ResponseEntity.status(HttpStatus.CONTENT_TOO_LARGE).build();
    }
    try {
      checkout.receive(body, request.getHeader("Stripe-Signature"));
      return ResponseEntity.noContent().build();
    } catch (UntrustedEventException _) {
      return ResponseEntity.badRequest().build();
    }
  }
}
