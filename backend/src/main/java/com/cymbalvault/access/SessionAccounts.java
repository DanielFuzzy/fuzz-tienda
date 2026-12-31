package com.cymbalvault.access;

import com.cymbalvault.access.api.SignedInAccounts;
import java.security.Principal;
import java.util.Optional;
import java.util.UUID;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;

/** Reads the account from the session that {@link AccountSessions} has loaded. */
@Component
class SessionAccounts implements SignedInAccounts {

  @Override
  public Optional<UUID> idOf(Principal principal) {
    Object signedIn =
        principal instanceof Authentication authentication
            ? authentication.getPrincipal()
            : principal;
    return signedIn instanceof SignedIn account
        ? Optional.ofNullable(account.accountId())
        : Optional.empty();
  }
}
