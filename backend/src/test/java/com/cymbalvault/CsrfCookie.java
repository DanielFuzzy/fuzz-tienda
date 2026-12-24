package com.cymbalvault;

import jakarta.servlet.http.Cookie;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/**
 * Sends a matching CSRF cookie and header, as the browser does. Spring's own {@code csrf()} helper
 * is avoided: it swaps the token repository of the shared context and so breaks later tests.
 */
public final class CsrfCookie {

  private CsrfCookie() {}

  public static RequestPostProcessor csrfCookie() {
    return request -> {
      request.setCookies(new Cookie("XSRF-TOKEN", "test-token"));
      request.addHeader("X-XSRF-TOKEN", "test-token");
      return request;
    };
  }
}
