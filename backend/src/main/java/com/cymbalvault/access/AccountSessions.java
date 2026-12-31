package com.cymbalvault.access;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpRequestResponseHolder;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.stereotype.Component;

/**
 * Remembers which account a session belongs to, with the account's session version and a
 * fingerprint of its password. Raising the version, or a new password, ends every session of the
 * account, and the role is read again at every request, so a new admin sees the private area at
 * once. Sessions hold nothing but text, so an update of a library can't make them unreadable.
 */
@Component
class AccountSessions implements SecurityContextRepository {

  static final String ATTRIBUTE = "account";

  /** Sessions from before accounts. They stay the owner's while his settings stay the same. */
  static final String EARLIER_ATTRIBUTE = "signed-in-with";

  private static final String LOADED = AccountSessions.class.getName() + ".loaded";

  private final Accounts accounts;
  private final OwnerProperties owner;
  private final String earlierFingerprint;

  AccountSessions(Accounts accounts, OwnerProperties owner) {
    this.accounts = accounts;
    this.owner = owner;
    this.earlierFingerprint = sha256(owner.username() + "\n" + owner.passwordHash());
  }

  @Override
  @SuppressWarnings("deprecation") // Part of the interface.
  public SecurityContext loadContext(HttpRequestResponseHolder holder) {
    SecurityContext context = SecurityContextHolder.createEmptyContext();
    load(holder.getRequest())
        .map(AccountSessions::authentication)
        .ifPresent(context::setAuthentication);
    return context;
  }

  @Override
  public void saveContext(
      SecurityContext context, HttpServletRequest request, HttpServletResponse response) {
    request.removeAttribute(LOADED);
    Authentication authentication = context.getAuthentication();
    Optional<Account> account =
        authentication != null
                && authentication.isAuthenticated()
                && authentication.getPrincipal() instanceof SignedIn signedIn
            ? accounts.byId(signedIn.accountId())
            : Optional.empty();
    if (account.isPresent()) {
      HttpSession session = request.getSession();
      session.setAttribute(ATTRIBUTE, value(account.get()));
      session.removeAttribute(EARLIER_ATTRIBUTE);
    } else if (request.getSession(false) instanceof HttpSession session) {
      session.removeAttribute(ATTRIBUTE);
      session.removeAttribute(EARLIER_ATTRIBUTE);
    }
  }

  @Override
  public boolean containsContext(HttpServletRequest request) {
    return load(request).isPresent();
  }

  static Authentication authentication(SignedIn signedIn) {
    List<GrantedAuthority> authorities = new ArrayList<>();
    authorities.add(new SimpleGrantedAuthority("ROLE_" + signedIn.role().name()));
    if (signedIn.owner()) {
      authorities.add(new SimpleGrantedAuthority("ROLE_OWNER"));
    }
    return UsernamePasswordAuthenticationToken.authenticated(signedIn, null, authorities);
  }

  SignedIn signedIn(Account account) {
    return new SignedIn(
        account.id(),
        account.owner() ? owner.username() : account.email(),
        account.role(),
        account.owner());
  }

  /** Once per request. */
  @SuppressWarnings("unchecked")
  private Optional<SignedIn> load(HttpServletRequest request) {
    if (request.getAttribute(LOADED) instanceof Optional<?> loaded) {
      return (Optional<SignedIn>) loaded;
    }
    Optional<SignedIn> found = find(request);
    request.setAttribute(LOADED, found);
    return found;
  }

  private Optional<SignedIn> find(HttpServletRequest request) {
    if (!(request.getSession(false) instanceof HttpSession session)) {
      return Optional.empty();
    }
    if (session.getAttribute(ATTRIBUTE) instanceof String value) {
      String[] parts = value.split(":", 3);
      if (parts.length != 3) {
        return Optional.empty();
      }
      UUID id;
      try {
        id = UUID.fromString(parts[0]);
      } catch (IllegalArgumentException _) {
        return Optional.empty();
      }
      return accounts
          .byId(id)
          .filter(account -> !account.disabled() && value.equals(value(account)))
          .map(this::signedIn);
    }
    if (earlierFingerprint.equals(session.getAttribute(EARLIER_ATTRIBUTE)) && owner.hasPassword()) {
      return accounts.owner().filter(account -> !account.disabled()).map(this::signedIn);
    }
    return Optional.empty();
  }

  private String value(Account account) {
    return account.id() + ":" + account.sessionVersion() + ":" + stamp(account);
  }

  /** Changes with the password, and for the owner also with his username. */
  private String stamp(Account account) {
    String secret =
        account.owner()
            ? owner.username() + "\n" + owner.passwordHash()
            : account.passwordHash() == null ? "" : account.passwordHash();
    return sha256(secret).substring(0, 16);
  }

  private static String sha256(String text) {
    try {
      return HexFormat.of()
          .formatHex(
              MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));
    } catch (NoSuchAlgorithmException exception) {
      throw new IllegalStateException(exception);
    }
  }
}
