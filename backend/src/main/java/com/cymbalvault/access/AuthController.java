package com.cymbalvault.access;

import com.cymbalvault.shared.domain.NotFoundException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.Locale;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Who is signed in, and the ways in besides the password, which Spring's form sign-in handles. The
 * session check also delivers the CSRF cookie.
 */
@RestController
@RequestMapping("/api/auth")
class AuthController {

  /**
   * @param username what other modules record as the author, kept for older frontends
   */
  record SessionView(
      boolean authenticated,
      String username,
      String name,
      String email,
      String role,
      boolean owner,
      boolean emailVerified) {

    static final SessionView NOBODY = new SessionView(false, null, null, null, null, false, false);
  }

  record ProvidersView(boolean google, String googleClientId) {}

  record SignUpRequest(
      @NotBlank @Size(max = 320) String email,
      @NotNull @Size(max = 200) String password,
      @Size(max = 100) String name,
      String language) {}

  record GoogleRequest(@NotBlank @Size(max = 8192) String credential, String language) {}

  record ConfirmRequest(@NotBlank @Size(max = 200) String token) {}

  record ForgotRequest(@NotBlank @Size(max = 320) String email) {}

  /**
   * @param emailsOn whether emails about accounts go out at all, which says nothing about whether
   *     an account has the email
   */
  record ForgotView(boolean emailsOn) {}

  record ResetRequest(
      @NotBlank @Size(max = 200) String token, @NotNull @Size(max = 200) String password) {}

  private final AccountService accounts;
  private final SignIns signIns;
  private final GoogleTokens google;

  AuthController(AccountService accounts, SignIns signIns, GoogleTokens google) {
    this.accounts = accounts;
    this.signIns = signIns;
    this.google = google;
  }

  @GetMapping("/session")
  SessionView session(@AuthenticationPrincipal Object principal) {
    if (!(principal instanceof SignedIn signedIn)) {
      return SessionView.NOBODY;
    }
    Account account = accounts.existing(signedIn.accountId());
    return new SessionView(
        true,
        signedIn.getName(),
        account.displayName(),
        account.email(),
        account.role().name().toLowerCase(Locale.ROOT),
        account.owner(),
        account.emailVerified());
  }

  @GetMapping("/providers")
  ProvidersView providers() {
    return google.enabled()
        ? new ProvidersView(true, google.clientId())
        : new ProvidersView(false, null);
  }

  /** Makes a client and signs it in. A welcome with a link to confirm the email goes out. */
  @PostMapping("/signup")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void signUp(
      @Valid @RequestBody SignUpRequest body,
      HttpServletRequest request,
      HttpServletResponse response) {
    Account account = accounts.signUp(body.email(), body.password(), body.name(), body.language());
    signIns.start(account, request, response);
    accounts.welcome(account.id());
  }

  @PostMapping("/google")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void google(
      @Valid @RequestBody GoogleRequest body,
      HttpServletRequest request,
      HttpServletResponse response) {
    if (!google.enabled()) {
      throw new NotFoundException("google_off", "Signing in with Google is not set up");
    }
    Account account = accounts.signInWithGoogle(google.check(body.credential()), body.language());
    signIns.start(account, request, response);
  }

  @PostMapping("/confirm")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void confirm(@Valid @RequestBody ConfirmRequest body) {
    accounts.confirm(body.token());
  }

  /** The same answer whether an account has the email or not. */
  @PostMapping("/password/forgot")
  ForgotView forgot(@Valid @RequestBody ForgotRequest body) {
    return new ForgotView(accounts.askForReset(body.email()));
  }

  /** Sets the new password with the link from the email, and signs in. */
  @PostMapping("/password/reset")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void reset(
      @Valid @RequestBody ResetRequest body,
      HttpServletRequest request,
      HttpServletResponse response) {
    Account account = accounts.resetPassword(body.token(), body.password());
    signIns.start(account, request, response);
  }

  @ExceptionHandler
  @ResponseStatus(HttpStatus.UNAUTHORIZED)
  ProblemDetail handle(GoogleTokens.InvalidToken exception) {
    ProblemDetail problem =
        ProblemDetail.forStatusAndDetail(
            HttpStatus.UNAUTHORIZED, "Google's answer could not be checked. Try again");
    problem.setProperty("code", "google_token_invalid");
    return problem;
  }
}
