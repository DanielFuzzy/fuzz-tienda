package com.cymbalvault.access;

import java.security.Principal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Lets the frontend ask who is signed in. The response also delivers the CSRF cookie. */
@RestController
@RequestMapping("/api/auth")
class SessionController {

  record SessionView(boolean authenticated, String username) {}

  @GetMapping("/session")
  SessionView session(Principal principal) {
    return principal == null
        ? new SessionView(false, null)
        : new SessionView(true, principal.getName());
  }
}
