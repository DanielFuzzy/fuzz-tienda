package com.cymbalvault.access;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.web.filter.OncePerRequestFilter;

/** Refuses a sign-in after too many attempts, before the password is looked at. */
class SignInLimitFilter extends OncePerRequestFilter {

  private static final Logger log = LoggerFactory.getLogger(SignInLimitFilter.class);

  private final SignInAttempts attempts;
  private final String addressHeader;

  /**
   * @param addressHeader where the proxy in front puts the client's address, or empty without one
   */
  SignInLimitFilter(SignInAttempts attempts, String addressHeader) {
    this.attempts = attempts;
    this.addressHeader = addressHeader;
  }

  @Override
  protected boolean shouldNotFilter(HttpServletRequest request) {
    return !HttpMethod.POST.matches(request.getMethod())
        || !SecurityConfiguration.LOGIN.equals(request.getServletPath());
  }

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain chain)
      throws ServletException, IOException {
    String address = address(request);
    if (!attempts.begin(address)) {
      log.warn("Too many sign-in attempts, refused another one");
      response.setStatus(429);
      response.setHeader(HttpHeaders.RETRY_AFTER, Long.toString(SignInAttempts.WINDOW.toSeconds()));
      response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
      response
          .getWriter()
          .write(
              """
              {"status":429,"code":"too_many_attempts",\
              "detail":"Too many attempts to sign in. Try again in 15 minutes"}\
              """);
      return;
    }
    chain.doFilter(request, response);
    if (response.getStatus() == HttpServletResponse.SC_NO_CONTENT) {
      attempts.succeeded(address);
    } else {
      log.warn("Failed attempt to sign in");
    }
  }

  private String address(HttpServletRequest request) {
    String forwarded = addressHeader.isBlank() ? null : request.getHeader(addressHeader);
    return forwarded == null ? request.getRemoteAddr() : forwarded;
  }
}
