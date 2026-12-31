package com.cymbalvault.access;

import org.springframework.security.authentication.AuthenticationProvider;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;

/**
 * Checks an email, or the owner's username, and a password. The form still calls the field {@code
 * username}, so that the owner's way in stays as it was.
 */
@Component
class PasswordSignIn implements AuthenticationProvider {

  private final AccountService service;
  private final AccountSessions sessions;

  PasswordSignIn(AccountService service, AccountSessions sessions) {
    this.service = service;
    this.sessions = sessions;
  }

  @Override
  public Authentication authenticate(Authentication authentication) {
    String login = authentication.getName();
    String password = authentication.getCredentials() instanceof String text ? text : "";
    return service
        .checkPassword(login, password)
        .map(sessions::signedIn)
        .map(AccountSessions::authentication)
        .orElseThrow(() -> new BadCredentialsException("Wrong email or password"));
  }

  @Override
  public boolean supports(Class<?> authentication) {
    return UsernamePasswordAuthenticationToken.class.isAssignableFrom(authentication);
  }
}
