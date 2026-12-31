package com.cymbalvault.access;

import com.cymbalvault.access.api.AccountContacts;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
class StoredContacts implements AccountContacts {

  private final Accounts accounts;

  StoredContacts(Accounts accounts) {
    this.accounts = accounts;
  }

  @Override
  public Optional<Contact> of(UUID accountId) {
    return accounts
        .byId(accountId)
        .map(account ->
            new Contact(
                account.email(), account.displayName(), account.language(), account.isAdmin()));
  }
}
