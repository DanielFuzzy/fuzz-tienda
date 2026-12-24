package com.cymbalvault.access;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpRequestResponseHolder;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.stereotype.Component;

/**
 * Remembers a sign-in as a fingerprint of the credentials that were valid at the time. Changing the
 * username or password therefore ends every session, and an update of a library can't make stored
 * sessions unreadable, because they hold nothing but text.
 */
@Component
class OwnerSessions implements SecurityContextRepository {

  private static final String ATTRIBUTE = "signed-in-with";

  private final OwnerProperties owner;
  private final String fingerprint;

  OwnerSessions(OwnerProperties owner) {
    this.owner = owner;
    this.fingerprint = fingerprint(owner);
  }

  @Override
  @SuppressWarnings("deprecation") // Part of the interface.
  public SecurityContext loadContext(HttpRequestResponseHolder holder) {
    SecurityContext context = SecurityContextHolder.createEmptyContext();
    if (containsContext(holder.getRequest())) {
      context.setAuthentication(
          UsernamePasswordAuthenticationToken.authenticated(
              owner.username(), null, List.of(new SimpleGrantedAuthority("ROLE_OWNER"))));
    }
    return context;
  }

  @Override
  public void saveContext(
      SecurityContext context, HttpServletRequest request, HttpServletResponse response) {
    Authentication authentication = context.getAuthentication();
    if (authentication != null && authentication.isAuthenticated()) {
      request.getSession().setAttribute(ATTRIBUTE, fingerprint);
    } else if (request.getSession(false) instanceof HttpSession session) {
      session.removeAttribute(ATTRIBUTE);
    }
  }

  @Override
  public boolean containsContext(HttpServletRequest request) {
    return request.getSession(false) instanceof HttpSession session
        && fingerprint.equals(session.getAttribute(ATTRIBUTE));
  }

  private static String fingerprint(OwnerProperties owner) {
    try {
      byte[] credentials =
          (owner.username() + "\n" + owner.passwordHash()).getBytes(StandardCharsets.UTF_8);
      return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(credentials));
    } catch (NoSuchAlgorithmException exception) {
      throw new IllegalStateException(exception);
    }
  }
}
