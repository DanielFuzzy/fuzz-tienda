package com.cymbalvault.access;

import com.cymbalvault.access.api.AccountDeleted;
import com.cymbalvault.shared.domain.ConflictException;
import com.cymbalvault.shared.domain.NotFoundException;
import com.cymbalvault.shared.domain.RuleViolationException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationStartedEvent;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Signing up, the ways in, confirming emails, and admin rights. */
@Service
class AccountService {

  private static final Logger log = LoggerFactory.getLogger(AccountService.class);

  static final int SHORTEST_PASSWORD = 10;

  /** bcrypt reads no further. */
  static final int LONGEST_PASSWORD_BYTES = 72;

  static final Duration CONFIRMATION_LIFETIME = Duration.ofDays(2);

  private static final Pattern EMAIL = Pattern.compile("[^@\\s]+@[^@\\s]+\\.[^@\\s]+");

  enum GrantState {
    ADMIN,
    WAITING
  }

  record AdminList(List<Account> admins, List<Accounts.Grant> waiting) {}

  private final Accounts accounts;
  private final OwnerProperties owner;
  private final PasswordEncoder passwords;
  private final AccountMail mail;
  private final Clock clock;
  private final ApplicationEventPublisher events;
  private final String publicUrl;
  private final SecureRandom random = new SecureRandom();

  /** Compared against when nobody has the email, so that both cases take as long. */
  private final String nobodysHash;

  AccountService(
      Accounts accounts,
      OwnerProperties owner,
      PasswordEncoder passwords,
      AccountMail mail,
      Clock clock,
      ApplicationEventPublisher events,
      @Value("${cymbal-vault.public-url}") String publicUrl) {
    this.accounts = accounts;
    this.owner = owner;
    this.passwords = passwords;
    this.mail = mail;
    this.clock = clock;
    this.events = events;
    this.publicUrl = publicUrl.strip().replaceAll("/+$", "");
    this.nobodysHash = passwords.encode(UUID.randomUUID().toString());
  }

  /**
   * Makes the owner's row follow the settings, so that whatever is in the data, he can sign in. An
   * account that somebody else made with his email gives way to him.
   */
  @EventListener(ApplicationStartedEvent.class)
  @Transactional
  public void tieOwner() {
    String email = owner.normalizedEmail();
    Optional<Account> current = accounts.owner();
    String googleSubject =
        current
            .filter(row -> email != null && email.equals(row.email()))
            .map(Account::googleSubject)
            .orElse(null);
    if (email != null) {
      Optional<Account> taken = accounts.byEmail(email).filter(row -> !row.owner());
      if (taken.isPresent()) {
        Account other = taken.get();
        log.warn("An account had the owner's email, it was removed so that the owner has it");
        if (googleSubject == null && other.emailVerified()) {
          googleSubject = other.googleSubject();
        }
        remove(other.id());
      }
    }
    if (current.isPresent()) {
      accounts.updateOwner(current.get().id(), email, owner.username(), googleSubject);
    } else {
      accounts.insert(
          new Account(
              UUID.randomUUID(),
              email,
              true,
              owner.username(),
              null,
              null,
              Role.ADMIN,
              true,
              "es",
              0,
              clock.instant(),
              null,
              false));
    }
    if (!owner.hasPassword() && email == null) {
      log.warn(
          "The vault is locked: the owner can't sign in until CYMBAL_OWNER_PASSWORD_HASH or"
              + " CYMBAL_OWNER_EMAIL is set, see docs/deployment.md");
    }
  }

  /** The owner signs in with his username or his email and the hash from the settings. */
  @Transactional
  public Optional<Account> checkPassword(String login, String password) {
    String name = login == null ? "" : login.strip();
    if (password == null || password.isEmpty() || name.isEmpty()) {
      return Optional.empty();
    }
    boolean ownersName =
        name.equals(owner.username())
            || (owner.hasEmail() && name.equalsIgnoreCase(owner.email().strip()));
    if (ownersName && owner.hasPassword() && passwords.matches(password, owner.passwordHash())) {
      return accounts.owner().filter(row -> !row.disabled()).map(this::signedIn);
    }
    Optional<Account> account =
        accounts.byEmail(name.toLowerCase(Locale.ROOT)).filter(row -> !row.owner());
    String hash = account.filter(Account::hasPassword).map(Account::passwordHash).orElse(null);
    if (hash == null) {
      passwords.matches(password, nobodysHash);
      return Optional.empty();
    }
    if (!passwords.matches(password, hash) || account.get().disabled()) {
      return Optional.empty();
    }
    return account.map(this::signedIn);
  }

  @Transactional
  public Account signUp(String email, String password, String name, String language) {
    String address = normalize(email);
    checkNewPassword(password, address);
    if (accounts.byEmail(address).isPresent()) {
      throw new ConflictException(
          "email_taken", "There is an account with this email already. Sign in instead");
    }
    Account account =
        new Account(
            UUID.randomUUID(),
            address,
            false,
            displayName(name, address),
            passwords.encode(password),
            null,
            Role.CLIENT,
            false,
            language(language),
            0,
            clock.instant(),
            clock.instant(),
            false);
    accounts.insert(account);
    return account;
  }

  /**
   * Signs in the account with this Google account, or links the one with the same email if Google
   * vouches for it, or makes a client.
   */
  @Transactional
  public Account signInWithGoogle(GoogleIdentity google, String language) {
    Optional<Account> linked = accounts.byGoogleSubject(google.subject());
    if (linked.isPresent()) {
      Account account = usable(linked.get());
      if (!account.emailVerified()
          && google.emailVerified()
          && google.email().equals(account.email())) {
        accounts.markVerified(account.id());
        applyWaitingGrant(account.email());
      }
      return signedIn(account);
    }
    Optional<Account> sameEmail = accounts.byEmail(google.email());
    if (sameEmail.isPresent()) {
      Account account = usable(sameEmail.get());
      if (!google.emailVerified()) {
        throw new ConflictException(
            "google_email_unverified",
            "Google doesn't vouch for this email, so it can't be linked to the account that has it");
      }
      if (account.hasGoogle()) {
        throw new ConflictException(
            "other_google_account", "Another Google account is linked to this email already");
      }
      // Somebody who never proved the email may have set the password, so it goes.
      accounts.linkGoogle(account.id(), google.subject(), !account.emailVerified());
      applyWaitingGrant(account.email());
      return signedIn(account);
    }
    Account account =
        new Account(
            UUID.randomUUID(),
            google.email(),
            google.emailVerified(),
            displayName(google.name(), google.email()),
            null,
            google.subject(),
            Role.CLIENT,
            false,
            language(language),
            0,
            clock.instant(),
            clock.instant(),
            false);
    accounts.insert(account);
    if (account.emailVerified()) {
      applyWaitingGrant(account.email());
    }
    return accounts.byId(account.id()).orElseThrow();
  }

  /**
   * Sends a new link to confirm the account's email, unless it is confirmed already.
   *
   * @return whether an email went out
   */
  @Transactional
  public boolean sendConfirmation(UUID accountId) {
    Account account = existing(accountId);
    if (account.emailVerified() || account.email() == null) {
      return false;
    }
    byte[] bytes = new byte[32];
    random.nextBytes(bytes);
    String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    accounts.saveConfirmation(
        sha256(token), account.id(), account.email(), clock.instant().plus(CONFIRMATION_LIFETIME));
    return mail.sendConfirmation(
        account.email(),
        account.displayName(),
        account.language(),
        publicUrl + "/cuenta/confirmar?token=" + token);
  }

  @Transactional
  public void confirm(String token) {
    UUID id =
        accounts
            .takeConfirmation(sha256(token == null ? "" : token), clock.instant())
            .orElseThrow(() ->
                new NotFoundException(
                    "confirmation_unknown",
                    "This link doesn't work any more. Ask for a new one on your account page"));
    Account account = existing(id);
    accounts.markVerified(id);
    applyWaitingGrant(account.email());
  }

  @Transactional
  public void rename(UUID accountId, String name) {
    Account account = existing(accountId);
    if (account.owner()) {
      throw new RuleViolationException(
          "owner_from_settings", "The owner's name comes from the settings");
    }
    accounts.rename(accountId, displayName(name, account.email()));
  }

  @Transactional
  public void delete(UUID accountId) {
    if (existing(accountId).owner()) {
      throw new ConflictException("owner_stays", "The owner's account can't be deleted");
    }
    remove(accountId);
  }

  /** Other modules forget what they kept for the account, in the same transaction. */
  private void remove(UUID accountId) {
    accounts.delete(accountId);
    events.publishEvent(new AccountDeleted(UUID.randomUUID(), clock.instant(), accountId));
  }

  @Transactional(readOnly = true)
  public AdminList admins() {
    return new AdminList(accounts.admins(), accounts.grants());
  }

  /** Right away for a confirmed email, otherwise once it is confirmed. */
  @Transactional
  public GrantState grantAdmin(String email, String byWhom) {
    String address = normalize(email);
    Optional<Account> account = accounts.byEmail(address);
    if (account.isPresent() && account.get().isAdmin()) {
      return GrantState.ADMIN;
    }
    if (account.isPresent() && account.get().emailVerified()) {
      accounts.changeRole(account.get().id(), Role.ADMIN, false);
      accounts.recordChange(address, "GRANTED", byWhom, clock.instant());
      return GrantState.ADMIN;
    }
    accounts.saveGrant(new Accounts.Grant(address, byWhom, clock.instant()));
    accounts.recordChange(address, "WAITING", byWhom, clock.instant());
    return GrantState.WAITING;
  }

  /** Makes the admin a client again and ends their sessions at once, or withdraws a grant. */
  @Transactional
  public void revokeAdmin(String email, String byWhom) {
    String address = normalize(email);
    Optional<Account> account = accounts.byEmail(address).filter(Account::isAdmin);
    if (account.isPresent()) {
      if (account.get().owner()) {
        throw new ConflictException("owner_stays", "The owner stays an admin");
      }
      accounts.changeRole(account.get().id(), Role.CLIENT, true);
      accounts.deleteGrant(address);
      accounts.recordChange(address, "REVOKED", byWhom, clock.instant());
    } else if (accounts.deleteGrant(address)) {
      accounts.recordChange(address, "WITHDRAWN", byWhom, clock.instant());
    } else {
      throw new NotFoundException("admin_unknown", "There is no admin with this email");
    }
  }

  @Transactional
  public void signedIn(UUID accountId) {
    accounts.signedIn(accountId, clock.instant());
  }

  Account existing(UUID id) {
    return accounts
        .byId(id)
        .orElseThrow(() -> new NotFoundException("account_unknown", "This account doesn't exist"));
  }

  /** Only for an email that is confirmed by now. */
  private void applyWaitingGrant(String email) {
    if (email == null) {
      return;
    }
    Optional<Accounts.Grant> grant = accounts.grant(email);
    Optional<Account> account = accounts.byEmail(email).filter(Account::emailVerified);
    if (grant.isPresent() && account.isPresent()) {
      accounts.changeRole(account.get().id(), Role.ADMIN, false);
      accounts.deleteGrant(email);
      accounts.recordChange(email, "APPLIED", grant.get().grantedBy(), clock.instant());
    }
  }

  private Account signedIn(Account account) {
    accounts.signedIn(account.id(), clock.instant());
    return accounts.byId(account.id()).orElseThrow();
  }

  private static Account usable(Account account) {
    if (account.disabled()) {
      throw new ConflictException("account_disabled", "This account is switched off");
    }
    return account;
  }

  private static String normalize(String email) {
    String address = email == null ? "" : email.strip().toLowerCase(Locale.ROOT);
    if (address.length() > 320 || !EMAIL.matcher(address).matches()) {
      throw new RuleViolationException("email_invalid", "This is not an email address");
    }
    return address;
  }

  private static void checkNewPassword(String password, String email) {
    if (password == null || password.codePointCount(0, password.length()) < SHORTEST_PASSWORD) {
      throw new RuleViolationException(
          "password_too_short", "The password needs at least 10 characters");
    }
    if (password.getBytes(StandardCharsets.UTF_8).length > LONGEST_PASSWORD_BYTES) {
      throw new RuleViolationException("password_too_long", "The password is too long");
    }
    String name = email.substring(0, email.indexOf('@'));
    if (name.length() >= 4 && password.toLowerCase(Locale.ROOT).contains(name)) {
      throw new RuleViolationException(
          "password_has_email", "The password must not contain your email");
    }
  }

  private static String displayName(String name, String email) {
    String clean = name == null ? "" : name.strip().replaceAll("\\s+", " ");
    if (clean.isEmpty()) {
      clean = email == null ? "" : email.substring(0, email.indexOf('@'));
    }
    return clean.length() > 100 ? clean.substring(0, 100) : clean;
  }

  private static String language(String language) {
    return "en".equals(language) ? "en" : "es";
  }

  static String sha256(String text) {
    try {
      return HexFormat.of()
          .formatHex(
              MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));
    } catch (NoSuchAlgorithmException exception) {
      throw new IllegalStateException(exception);
    }
  }
}
