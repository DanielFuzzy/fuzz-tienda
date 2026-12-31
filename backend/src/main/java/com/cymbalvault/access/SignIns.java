package com.cymbalvault.access;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

/** Starts a session for an account that signed up or came with Google. */
@Component
class SignIns {

  private final AccountSessions sessions;

  SignIns(AccountSessions sessions) {
    this.sessions = sessions;
  }

  void start(Account account, HttpServletRequest request, HttpServletResponse response) {
    // A new session id, so that one that somebody planted before is worth nothing.
    if (request.getSession(false) instanceof HttpSession) {
      request.changeSessionId();
    } else {
      request.getSession(true);
    }
    SecurityContext context = SecurityContextHolder.createEmptyContext();
    context.setAuthentication(AccountSessions.authentication(sessions.signedIn(account)));
    SecurityContextHolder.setContext(context);
    sessions.saveContext(context, request, response);
  }
}
