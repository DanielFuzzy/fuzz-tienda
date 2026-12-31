package com.cymbalvault.access;

import static org.assertj.core.api.Assertions.assertThat;

import com.cymbalvault.IntegrationTest;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;

@IntegrationTest
class AccountsIT {

  private static final String PASSWORD = "a long enough secret";

  @Autowired JdbcTemplate jdbc;
  @Autowired GoogleTokensStub google;

  @LocalServerPort int port;

  private Browser owner;

  /** Signing in also starts the count of failed attempts again, which these tests make many of. */
  @BeforeEach
  void ownerSignsIn() throws Exception {
    owner = new Browser(port);
    assertThat(owner.signIn("owner", "vault-dev").statusCode()).isEqualTo(204);
  }

  @AfterEach
  void googleOff() {
    google.switchOn(false);
    owner.close();
  }

  private static String email() {
    return "client-" + UUID.randomUUID() + "@example.com";
  }

  @Test
  void clientSignsUpSeesOnlyTheirOwnAccountAndSignsInAgain() throws Exception {
    String email = email();
    try (Browser client = new Browser(port)) {
      assertThat(client.signUp(email, PASSWORD).statusCode()).isEqualTo(204);
      assertThat(client.get("/api/auth/session").body())
          .contains("\"authenticated\":true", "\"role\":\"client\"", "\"owner\":false", email);
      assertThat(client.status("/api/cymbals")).isEqualTo(403);
      assertThat(client.status("/api/admins")).isEqualTo(403);
      assertThat(client.get("/api/me").body()).contains(email, "\"emailVerified\":false");
      assertThat(client.status("/api/showroom/cymbals")).isNotIn(401, 403);

      assertThat(client.signOut().statusCode()).isEqualTo(204);
      assertThat(client.status("/api/me")).isEqualTo(401);
      assertThat(client.signIn(email.toUpperCase(), PASSWORD).statusCode()).isEqualTo(204);
      assertThat(client.status("/api/me")).isEqualTo(200);
      assertThat(client.signIn(email, "the wrong secret").statusCode()).isEqualTo(401);
    }
  }

  @Test
  void signUpRefusesTakenEmailsAndWeakPasswords() throws Exception {
    String email = email();
    try (Browser first = new Browser(port);
        Browser second = new Browser(port)) {
      assertThat(first.signUp(email, PASSWORD).statusCode()).isEqualTo(204);
      assertThat(second.signUp(email, PASSWORD).body()).contains("email_taken");
      assertThat(second.signUp("owner@vault.test", PASSWORD).body()).contains("email_taken");
      assertThat(second.signUp(email(), "short").body()).contains("password_too_short");
      assertThat(second.signUp("someone@example.com", "someone-1234567").body())
          .contains("password_has_email");
      assertThat(second.signUp("no email", PASSWORD).body()).contains("email_invalid");
    }
  }

  @Test
  void ownerSignsInWithUsernameOrEmail() throws Exception {
    assertThat(owner.get("/api/auth/session").body())
        .contains("\"username\":\"owner\"", "\"role\":\"admin\"", "\"owner\":true");
    try (Browser other = new Browser(port)) {
      assertThat(other.signIn("Owner@Vault.test", "vault-dev").statusCode()).isEqualTo(204);
      assertThat(other.status("/api/admins")).isEqualTo(200);
    }
  }

  @Test
  void grantToAnUnconfirmedAccountWaitsUntilTheEmailIsConfirmed() throws Exception {
    String email = email();
    try (Browser client = new Browser(port)) {
      client.signUp(email, PASSWORD);
      assertThat(owner.json("POST", "/api/admins", "{\"email\":\"" + email + "\"}").body())
          .contains("WAITING");
      assertThat(client.status("/api/cymbals")).as("not confirmed").isEqualTo(403);
      assertThat(owner.get("/api/admins").body()).contains("\"waiting\":[", "\"email\":\"" + email);

      assertThat(confirm("not-a-token").statusCode()).isEqualTo(404);
      String token = UUID.randomUUID().toString();
      jdbc.update(
          "insert into access.email_confirmation (token_hash, account_id, email, expires_at)"
              + " select ?, id, email, now() + interval '1 day' from access.account where email = ?",
          AccountService.sha256(token),
          email);
      assertThat(confirm(token).statusCode()).isEqualTo(204);
      assertThat(confirm(token).statusCode()).as("only once").isEqualTo(404);

      assertThat(client.status("/api/cymbals")).as("at the next request").isEqualTo(200);
      assertThat(changes(email)).containsExactly("WAITING", "APPLIED");
    }
  }

  @Test
  void anExpiredConfirmationDoesNothing() throws Exception {
    String email = email();
    try (Browser client = new Browser(port)) {
      client.signUp(email, PASSWORD);
      String token = UUID.randomUUID().toString();
      jdbc.update(
          "insert into access.email_confirmation (token_hash, account_id, email, expires_at)"
              + " select ?, id, email, now() - interval '1 minute' from access.account where email = ?",
          AccountService.sha256(token),
          email);
      assertThat(confirm(token).statusCode()).isEqualTo(404);
      assertThat(client.get("/api/me").body()).contains("\"emailVerified\":false");
      assertThat(client.get("/api/me/confirmation").statusCode()).isEqualTo(405);
      assertThat(client.json("POST", "/api/me/confirmation", "").body())
          .as("sending is off in the tests")
          .contains("\"sent\":false");
    }
  }

  @Test
  void grantToAConfirmedAccountAppliesAtOnceAndRemovalEndsItsSessions() throws Exception {
    String email = email();
    try (Browser client = new Browser(port);
        Browser sameClientElsewhere = new Browser(port)) {
      client.signUp(email, PASSWORD);
      jdbc.update("update access.account set email_verified = true where email = ?", email);
      sameClientElsewhere.signIn(email, PASSWORD);

      assertThat(
              owner
                  .json("POST", "/api/admins", "{\"email\":\"" + email.toUpperCase() + "\"}")
                  .body())
          .contains("\"state\":\"ADMIN\"");
      assertThat(client.status("/api/cymbals")).isEqualTo(200);
      assertThat(client.status("/api/admins")).as("only the owner").isEqualTo(403);
      assertThat(owner.get("/api/admins").body()).contains(email);

      assertThat(owner.delete("/api/admins/" + email).statusCode()).isEqualTo(204);
      assertThat(client.status("/api/me")).isEqualTo(401);
      assertThat(sameClientElsewhere.status("/api/me")).isEqualTo(401);

      client.signIn(email, PASSWORD);
      assertThat(client.get("/api/auth/session").body()).contains("\"role\":\"client\"");
      assertThat(client.status("/api/cymbals")).isEqualTo(403);
      assertThat(changes(email)).containsExactly("GRANTED", "REVOKED");
    }
  }

  @Test
  void theOwnerStaysAndOnlyHeManagesAdmins() throws Exception {
    assertThat(owner.delete("/api/admins/owner@vault.test").body()).contains("owner_stays");
    assertThat(owner.delete("/api/admins/" + email()).statusCode()).isEqualTo(404);
    assertThat(owner.json("DELETE", "/api/me", "").body()).contains("owner_stays");
    assertThat(owner.json("POST", "/api/admins", "{\"email\":\"nonsense\"}").body())
        .contains("email_invalid");
  }

  @Test
  void aWaitingGrantCanBeWithdrawn() throws Exception {
    String email = email();
    owner.json("POST", "/api/admins", "{\"email\":\"" + email + "\"}");
    assertThat(owner.delete("/api/admins/" + email).statusCode()).isEqualTo(204);
    assertThat(owner.get("/api/admins").body()).doesNotContain(email);
    assertThat(changes(email)).containsExactly("WAITING", "WITHDRAWN");
  }

  @Test
  void clientRenamesAndDeletesTheirAccount() throws Exception {
    String email = email();
    try (Browser client = new Browser(port)) {
      client.signUp(email, PASSWORD);
      assertThat(client.json("PUT", "/api/me/name", "{\"name\":\"  Ana   Pérez \"}").statusCode())
          .isEqualTo(204);
      assertThat(client.get("/api/me").body()).contains("\"name\":\"Ana Pérez\"");
      assertThat(client.json("DELETE", "/api/me", "").statusCode()).isEqualTo(204);
      assertThat(client.status("/api/me")).isEqualTo(401);
      assertThat(client.signIn(email, PASSWORD).statusCode()).isEqualTo(401);
    }
  }

  @Test
  void googleIsOffWithoutItsSettings() throws Exception {
    assertThat(owner.get("/api/auth/providers").body()).contains("\"google\":false");
    try (Browser visitor = new Browser(port)) {
      assertThat(visitor.google(GoogleTokensStub.token("x", email(), true)).statusCode())
          .isEqualTo(404);
    }
  }

  @Test
  void visitorSignsUpWithGoogleAndComesBack() throws Exception {
    google.switchOn(true);
    assertThat(owner.get("/api/auth/providers").body())
        .contains("\"google\":true", GoogleTokensStub.CLIENT_ID);
    String email = email();
    String subject = UUID.randomUUID().toString();
    try (Browser visitor = new Browser(port)) {
      assertThat(visitor.google(GoogleTokensStub.token(subject, email, true)).statusCode())
          .isEqualTo(204);
      assertThat(visitor.get("/api/me").body())
          .contains("\"google\":true", "\"password\":false", "\"emailVerified\":true");
      assertThat(visitor.status("/api/cymbals")).isEqualTo(403);
    }
    try (Browser again = new Browser(port)) {
      again.google(GoogleTokensStub.token(subject, email, true));
      assertThat(again.get("/api/me").body()).contains(email);
    }
    assertThat(
            jdbc.queryForObject(
                "select count(*) from access.account where email = ?", Integer.class, email))
        .isOne();
  }

  @Test
  void googleLinksAPasswordAccountOnlyForAVerifiedEmail() throws Exception {
    google.switchOn(true);
    String email = email();
    try (Browser client = new Browser(port);
        Browser visitor = new Browser(port)) {
      client.signUp(email, PASSWORD);

      assertThat(visitor.google(GoogleTokensStub.token("u-" + email, email, false)).body())
          .contains("google_email_unverified");
      assertThat(client.status("/api/me")).isEqualTo(200);

      assertThat(visitor.google(GoogleTokensStub.token("v-" + email, email, true)).statusCode())
          .isEqualTo(204);
      assertThat(visitor.get("/api/me").body()).contains(email, "\"google\":true");
      assertThat(client.status("/api/me")).as("the link ends other sessions").isEqualTo(401);
      assertThat(client.signIn(email, PASSWORD).statusCode())
          .as("nobody had proved the email, so the password went")
          .isEqualTo(401);

      try (Browser second = new Browser(port)) {
        assertThat(second.google(GoogleTokensStub.token("w-" + email, email, true)).body())
            .contains("other_google_account");
      }
    }
  }

  @Test
  void googleKeepsThePasswordOfAConfirmedAccount() throws Exception {
    google.switchOn(true);
    String email = email();
    try (Browser client = new Browser(port)) {
      client.signUp(email, PASSWORD);
      jdbc.update("update access.account set email_verified = true where email = ?", email);
      client.google(GoogleTokensStub.token("k-" + email, email, true));
      client.signOut();
      assertThat(client.signIn(email, PASSWORD).statusCode()).isEqualTo(204);
    }
  }

  @Test
  void grantBeforeGoogleSignUpApplies() throws Exception {
    google.switchOn(true);
    String email = email();
    owner.json("POST", "/api/admins", "{\"email\":\"" + email + "\"}");
    try (Browser newcomer = new Browser(port)) {
      newcomer.google(GoogleTokensStub.token("g-" + email, email, true));
      assertThat(newcomer.status("/api/cymbals")).isEqualTo(200);
    }
    try (Browser unverified = new Browser(port)) {
      String other = email();
      owner.json("POST", "/api/admins", "{\"email\":\"" + other + "\"}");
      unverified.google(GoogleTokensStub.token("h-" + other, other, false));
      assertThat(unverified.status("/api/cymbals")).isEqualTo(403);
    }
  }

  @Test
  void ownerSignsInWithGoogleAtHisEmail() throws Exception {
    google.switchOn(true);
    try (Browser browser = new Browser(port)) {
      String subject =
          jdbc.queryForObject(
              "select coalesce(google_subject, 'owner-google') from access.account where owner",
              String.class);
      assertThat(
              browser
                  .google(GoogleTokensStub.token(subject, "owner@vault.test", true))
                  .statusCode())
          .isEqualTo(204);
      assertThat(browser.get("/api/auth/session").body())
          .contains("\"username\":\"owner\"", "\"owner\":true");
      assertThat(browser.status("/api/admins")).isEqualTo(200);
    }
  }

  @Test
  void aWrongGoogleTokenIsRefused() throws Exception {
    google.switchOn(true);
    try (Browser visitor = new Browser(port)) {
      assertThat(visitor.google("forged").statusCode()).isEqualTo(401);
      assertThat(visitor.status("/api/me")).isEqualTo(401);
    }
  }

  private java.net.http.HttpResponse<String> confirm(String token) throws Exception {
    try (Browser anybody = new Browser(port)) {
      return anybody.json("POST", "/api/auth/confirm", "{\"token\":\"" + token + "\"}");
    }
  }

  private java.util.List<String> changes(String email) {
    return jdbc.queryForList(
        "select change from access.admin_change where email = ? order by id", String.class, email);
  }
}
