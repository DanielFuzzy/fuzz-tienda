package com.cymbalvault.access;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.Locale;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** A person's own account, for clients and admins alike. */
@RestController
@RequestMapping("/api/me")
class MeController {

  record MeView(
      String email,
      String name,
      boolean emailVerified,
      boolean password,
      boolean google,
      String role,
      boolean owner,
      Instant createdAt) {}

  record NameRequest(@Size(max = 100) String name) {}

  record ConfirmationView(boolean sent) {}

  private final AccountService accounts;

  MeController(AccountService accounts) {
    this.accounts = accounts;
  }

  @GetMapping
  MeView me(@AuthenticationPrincipal SignedIn me) {
    Account account = accounts.existing(me.accountId());
    return new MeView(
        account.email(),
        account.displayName(),
        account.emailVerified(),
        account.hasPassword() || account.owner(),
        account.hasGoogle(),
        account.role().name().toLowerCase(Locale.ROOT),
        account.owner(),
        account.createdAt());
  }

  @PutMapping("/name")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void rename(@AuthenticationPrincipal SignedIn me, @Valid @RequestBody NameRequest body) {
    accounts.rename(me.accountId(), body.name());
  }

  @PostMapping("/confirmation")
  ConfirmationView sendConfirmation(@AuthenticationPrincipal SignedIn me) {
    return new ConfirmationView(accounts.sendConfirmation(me.accountId()));
  }

  /** Deletes the account for good and signs out. The owner's account stays. */
  @DeleteMapping
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void delete(@AuthenticationPrincipal SignedIn me, HttpServletRequest request) {
    accounts.delete(me.accountId());
    SecurityContextHolder.clearContext();
    if (request.getSession(false) instanceof HttpSession session) {
      session.invalidate();
    }
  }
}
