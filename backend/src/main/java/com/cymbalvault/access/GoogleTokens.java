package com.cymbalvault.access;

import java.util.Set;
import java.util.function.Supplier;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.stereotype.Component;

/**
 * Checks the ID token that Google's button gives the browser: signed with one of Google's keys,
 * issued by Google, for this application's client ID, and not expired. The keys are fetched and
 * kept by Nimbus.
 */
@Component
class GoogleTokens {

  static final String GOOGLE_KEYS = "https://www.googleapis.com/oauth2/v3/certs";
  static final Set<String> ISSUERS = Set.of("accounts.google.com", "https://accounts.google.com");

  /** A token that is not one of Google's for this application, or says too little. */
  static final class InvalidToken extends RuntimeException {
    InvalidToken(String message, Throwable cause) {
      super(message, cause);
    }
  }

  private final AccountProperties properties;
  private final Supplier<JwtDecoder> decoders;
  private volatile JwtDecoder decoder;

  @Autowired
  GoogleTokens(AccountProperties properties) {
    this(
        properties,
        () ->
            NimbusJwtDecoder.withJwkSetUri(GOOGLE_KEYS)
                .jwsAlgorithm(SignatureAlgorithm.RS256)
                .build());
  }

  /** For tests, which sign with keys of their own. */
  GoogleTokens(AccountProperties properties, Supplier<JwtDecoder> decoders) {
    this.properties = properties;
    this.decoders = decoders;
  }

  boolean enabled() {
    return properties.googleEnabled();
  }

  /** Public: the browser needs it for the button. */
  String clientId() {
    return properties.googleClientId().strip();
  }

  GoogleIdentity check(String token) {
    if (token == null || token.isBlank()) {
      throw new InvalidToken("No token", null);
    }
    Jwt jwt;
    try {
      jwt = decoder().decode(token);
    } catch (JwtException exception) {
      throw new InvalidToken("Not a valid token from Google", exception);
    }
    String email = jwt.getClaimAsString("email");
    if (jwt.getSubject() == null || email == null || email.isBlank()) {
      throw new InvalidToken("The token names no account or email", null);
    }
    return new GoogleIdentity(
        jwt.getSubject(),
        email,
        Boolean.TRUE.equals(jwt.getClaimAsBoolean("email_verified")),
        jwt.getClaimAsString("name"));
  }

  private JwtDecoder decoder() {
    JwtDecoder current = decoder;
    if (current == null) {
      synchronized (this) {
        current = decoder;
        if (current == null) {
          current = decoders.get();
          if (current instanceof NimbusJwtDecoder nimbus) {
            nimbus.setJwtValidator(validator());
          }
          decoder = current;
        }
      }
    }
    return current;
  }

  private OAuth2TokenValidator<Jwt> validator() {
    String clientId = clientId();
    OAuth2TokenValidator<Jwt> issuer =
        jwt ->
            jwt.getClaimAsString("iss") instanceof String iss && ISSUERS.contains(iss)
                ? OAuth2TokenValidatorResult.success()
                : OAuth2TokenValidatorResult.failure(
                    new OAuth2Error("invalid_token", "Not issued by Google", null));
    OAuth2TokenValidator<Jwt> audience =
        jwt ->
            jwt.getAudience() != null && jwt.getAudience().contains(clientId)
                ? OAuth2TokenValidatorResult.success()
                : OAuth2TokenValidatorResult.failure(
                    new OAuth2Error("invalid_token", "Issued for another application", null));
    return new DelegatingOAuth2TokenValidator<>(JwtValidators.createDefault(), issuer, audience);
  }
}
