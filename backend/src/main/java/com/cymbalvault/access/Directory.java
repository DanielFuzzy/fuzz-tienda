package com.cymbalvault.access;

import com.cymbalvault.access.api.AccountDirectory;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Reads people from the accounts, without their passwords or sessions. */
@Component
class Directory implements AccountDirectory {

  private final Accounts accounts;

  Directory(Accounts accounts) {
    this.accounts = accounts;
  }

  @Override
  @Transactional(readOnly = true)
  public Optional<Person> person(UUID accountId) {
    return accounts.byId(accountId).map(Directory::person);
  }

  @Override
  @Transactional(readOnly = true)
  public List<Person> admins() {
    return accounts.admins().stream().map(Directory::person).toList();
  }

  private static Person person(Account account) {
    return new Person(
        account.id(),
        account.email() == null ? "" : account.email(),
        account.displayName(),
        account.language(),
        account.isAdmin());
  }
}
