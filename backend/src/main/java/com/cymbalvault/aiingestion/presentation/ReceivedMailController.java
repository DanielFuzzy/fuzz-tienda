package com.cymbalvault.aiingestion.presentation;

import com.cymbalvault.aiingestion.application.PurchaseEmails;
import com.cymbalvault.aiingestion.application.PurchaseMailbox.UntrustedNoticeException;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Where the service that receives emails announces them. The only address below /api, apart from
 * signing in, that works without a session: a signature takes its place.
 */
@RestController
@Tag(name = "Ingestion")
class ReceivedMailController {

  /** An announcement holds names and addresses, but no content. */
  private static final int MAX_BYTES = 262_144;

  private final PurchaseEmails emails;

  ReceivedMailController(PurchaseEmails emails) {
    this.emails = emails;
  }

  @PostMapping("/api/mail/received")
  @Operation(summary = "For the service that receives emails. Needs its signature")
  ResponseEntity<Void> received(HttpServletRequest request) throws IOException {
    byte[] body = request.getInputStream().readNBytes(MAX_BYTES + 1);
    if (body.length > MAX_BYTES) {
      return ResponseEntity.status(HttpStatus.CONTENT_TOO_LARGE).build();
    }
    try {
      emails.announce(request::getHeader, body);
      return ResponseEntity.noContent().build();
    } catch (UntrustedNoticeException _) {
      return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
    }
  }
}
