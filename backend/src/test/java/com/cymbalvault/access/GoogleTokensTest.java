package com.cymbalvault.access;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nimbusds.jwt.JWTClaimsSet;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import org.junit.jupiter.api.Test;

class GoogleTokensTest {

  private final GoogleTokensStub google = new GoogleTokensStub();

  @Test
  void readsAValidToken() {
    GoogleIdentity identity =
        google.check(GoogleTokensStub.token("sub-1", "Ana@Example.com", true));
    assertThat(identity.subject()).isEqualTo("sub-1");
    assertThat(identity.email()).isEqualTo("ana@example.com");
    assertThat(identity.emailVerified()).isTrue();
    assertThat(identity.name()).isEqualTo("Test Person");
  }

  @Test
  void tellsAnUnverifiedEmail() {
    assertThat(
            google.check(GoogleTokensStub.token("sub-1", "ana@example.com", false)).emailVerified())
        .isFalse();
  }

  @Test
  void refusesASignatureOfAnotherKey() {
    String token =
        GoogleTokensStub.sign(
            new JWTClaimsSet.Builder()
                .issuer("https://accounts.google.com")
                .audience(GoogleTokensStub.CLIENT_ID)
                .subject("sub-1")
                .expirationTime(Date.from(Instant.now().plus(Duration.ofHours(1))))
                .claim("email", "ana@example.com")
                .build(),
            GoogleTokensStub.key());
    assertThatThrownBy(() -> google.check(token)).isInstanceOf(GoogleTokens.InvalidToken.class);
  }

  @Test
  void refusesATokenForAnotherApplication() {
    String token =
        GoogleTokensStub.token(
            "sub-1", "ana@example.com", true, claims -> claims.audience("someone-else"));
    assertThatThrownBy(() -> google.check(token)).isInstanceOf(GoogleTokens.InvalidToken.class);
  }

  @Test
  void refusesAnExpiredToken() {
    Instant past = Instant.now().minus(Duration.ofHours(3));
    String token =
        GoogleTokensStub.token(
            "sub-1",
            "ana@example.com",
            true,
            claims ->
                claims
                    .issueTime(Date.from(past))
                    .expirationTime(Date.from(past.plus(Duration.ofHours(1)))));
    assertThatThrownBy(() -> google.check(token)).isInstanceOf(GoogleTokens.InvalidToken.class);
  }

  @Test
  void refusesAnotherIssuer() {
    String token =
        GoogleTokensStub.token(
            "sub-1", "ana@example.com", true, claims -> claims.issuer("https://evil.example"));
    assertThatThrownBy(() -> google.check(token)).isInstanceOf(GoogleTokens.InvalidToken.class);
  }

  @Test
  void refusesATokenWithoutEmailOrNonsense() {
    String token =
        GoogleTokensStub.token(
            "sub-1", "ana@example.com", true, claims -> claims.claim("email", null));
    assertThatThrownBy(() -> google.check(token)).isInstanceOf(GoogleTokens.InvalidToken.class);
    assertThatThrownBy(() -> google.check("not-a-token"))
        .isInstanceOf(GoogleTokens.InvalidToken.class);
    assertThatThrownBy(() -> google.check(" ")).isInstanceOf(GoogleTokens.InvalidToken.class);
  }
}
