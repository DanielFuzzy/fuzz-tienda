package com.cymbalvault.access;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Only for the owner: who is an admin, and who will be once their email is confirmed. */
@RestController
@RequestMapping("/api/admins")
class AdminController {

  record AdminView(String email, String name, boolean owner, Instant lastSignInAt) {}

  record WaitingView(String email, String grantedBy, Instant grantedAt) {}

  record AdminsView(List<AdminView> admins, List<WaitingView> waiting) {}

  record GrantRequest(@NotBlank @Size(max = 320) String email) {}

  record GrantView(String email, AccountService.GrantState state) {}

  private final AccountService accounts;

  AdminController(AccountService accounts) {
    this.accounts = accounts;
  }

  @GetMapping
  AdminsView list() {
    AccountService.AdminList list = accounts.admins();
    return new AdminsView(
        list.admins().stream()
            .map(admin ->
                new AdminView(
                    admin.email(), admin.displayName(), admin.owner(), admin.lastSignInAt()))
            .toList(),
        list.waiting().stream()
            .map(grant -> new WaitingView(grant.email(), grant.grantedBy(), grant.grantedAt()))
            .toList());
  }

  @PostMapping
  GrantView grant(@AuthenticationPrincipal SignedIn me, @Valid @RequestBody GrantRequest body) {
    String email = body.email().strip().toLowerCase(Locale.ROOT);
    return new GrantView(email, accounts.grantAdmin(email, me.getName()));
  }

  @DeleteMapping("/{email}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void revoke(@AuthenticationPrincipal SignedIn me, @PathVariable String email) {
    accounts.revokeAdmin(email, me.getName());
  }
}
