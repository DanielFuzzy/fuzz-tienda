package com.cymbalvault.access;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.function.UnaryOperator;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;

/**
 * Google's side of signing in, with a key of the tests. Off unless a test switches it on, so that
 * the rest of the tests see the application as it is without Google's settings.
 */
public class GoogleTokensStub extends GoogleTokens {

  static final String CLIENT_ID = "test-client.apps.googleusercontent.com";

  private static final RSAKey KEY = key();

  private volatile boolean on;

  GoogleTokensStub() {
    super(
        new AccountProperties(CLIENT_ID, null),
        () -> {
          try {
            return NimbusJwtDecoder.withPublicKey(KEY.toRSAPublicKey()).build();
          } catch (JOSEException exception) {
            throw new IllegalStateException(exception);
          }
        });
  }

  @Override
  boolean enabled() {
    return on;
  }

  void switchOn(boolean on) {
    this.on = on;
  }

  /** A token as Google would give it, changed by the tests where they need. */
  static String token(
      String subject, String email, boolean verified, UnaryOperator<JWTClaimsSet.Builder> change) {
    Instant now = Instant.now();
    JWTClaimsSet.Builder claims =
        new JWTClaimsSet.Builder()
            .issuer("https://accounts.google.com")
            .audience(CLIENT_ID)
            .subject(subject)
            .issueTime(Date.from(now))
            .expirationTime(Date.from(now.plus(Duration.ofHours(1))))
            .claim("email", email)
            .claim("email_verified", verified)
            .claim("name", "Test Person");
    return sign(change.apply(claims).build(), KEY);
  }

  static String token(String subject, String email, boolean verified) {
    return token(subject, email, verified, UnaryOperator.identity());
  }

  static String sign(JWTClaimsSet claims, RSAKey key) {
    try {
      SignedJWT jwt =
          new SignedJWT(
              new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(key.getKeyID()).build(), claims);
      jwt.sign(new RSASSASigner(key));
      return jwt.serialize();
    } catch (JOSEException exception) {
      throw new IllegalStateException(exception);
    }
  }

  static RSAKey key() {
    try {
      return new RSAKeyGenerator(2048).keyID("test").generate();
    } catch (JOSEException exception) {
      throw new IllegalStateException(exception);
    }
  }

  @TestConfiguration(proxyBeanMethods = false)
  public static class Configuration {

    @Bean
    @Primary
    GoogleTokensStub googleTokensStub() {
      return new GoogleTokensStub();
    }
  }
}
