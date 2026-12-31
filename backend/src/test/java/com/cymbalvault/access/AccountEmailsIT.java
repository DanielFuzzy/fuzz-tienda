package com.cymbalvault.access;

import static org.assertj.core.api.Assertions.assertThat;

import com.cymbalvault.IntegrationTest;
import com.cymbalvault.email.OutgoingStub;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;

/** The emails of the accounts, and setting a password with the link from one. */
@IntegrationTest
class AccountEmailsIT {

  private static final String PASSWORD = "a long enough secret";
  private static final String NEW_PASSWORD = "another long secret";
  private static final Pattern TOKEN = Pattern.compile("token=([A-Za-z0-9_-]+)");

  @Autowired OutgoingStub emails;
  @Autowired JdbcTemplate jdbc;

  @LocalServerPort int port;

  private Browser owner;

  @BeforeEach
  void switchOn() throws Exception {
    emails.switchOn(true);
    owner = new Browser(port);
    assertThat(owner.signIn("owner", "vault-dev").statusCode()).isEqualTo(204);
  }

  @AfterEach
  void switchOff() {
    emails.switchOn(false);
    owner.close();
  }

  private static String email() {
    return "mail-" + UUID.randomUUID() + "@example.com";
  }

  private static String token(OutgoingStub.Sent email) {
    Matcher matcher = TOKEN.matcher(email.email().text());
    assertThat(matcher.find()).as("a link with a token").isTrue();
    return matcher.group(1);
  }

  @Test
  void signingUpSendsAWelcomeWhoseLinkConfirmsTheEmail() throws Exception {
    String email = email();
    try (Browser client = new Browser(port)) {
      client.signUp(email, PASSWORD);
      OutgoingStub.Sent welcome = emails.awaitEmail(email, "Te damos la bienvenida");
      assertThat(welcome.from()).isEqualTo(OutgoingStub.FROM);
      assertThat(welcome.email().html()).contains("Hola, Test Client:", "/cuenta/confirmar?token=");
      assertThat(
              client
                  .json("POST", "/api/auth/confirm", "{\"token\":\"" + token(welcome) + "\"}")
                  .statusCode())
          .isEqualTo(204);
      assertThat(client.get("/api/me").body()).contains("\"emailVerified\":true");

      assertThat(client.json("POST", "/api/me/confirmation", "").body())
          .as("nothing left to confirm")
          .contains("\"sent\":false");
    }
  }

  @Test
  void aNewLinkToConfirmGoesOutAtOnce() throws Exception {
    String email = email();
    try (Browser client = new Browser(port)) {
      client.signUp(email, PASSWORD);
      assertThat(client.json("POST", "/api/me/confirmation", "").body())
          .contains("\"sent\":true");
      assertThat(emails.awaitEmail(email, "Confirma tu correo").email().text())
          .contains("/cuenta/confirmar?token=");
    }
  }

  @Test
  void aForgottenPasswordIsSetAgainWithTheLinkOnce() throws Exception {
    String email = email();
    try (Browser client = new Browser(port);
        Browser elsewhere = new Browser(port);
        Browser visitor = new Browser(port)) {
      client.signUp(email, PASSWORD);
      elsewhere.signIn(email, PASSWORD);

      assertThat(forgot(visitor, email.toUpperCase()).body()).contains("\"emailsOn\":true");
      OutgoingStub.Sent reset = emails.awaitEmail(email, "Restablece tu contraseña");
      String token = token(reset);
      assertThat(reset.email().text()).contains("/cuenta/nueva-contrasena?token=");

      assertThat(reset(visitor, token, "short").body()).contains("password_too_short");
      assertThat(reset(visitor, token, NEW_PASSWORD).statusCode()).isEqualTo(204);
      assertThat(visitor.get("/api/me").body())
          .as("signed in, and the email counts as confirmed")
          .contains(email, "\"emailVerified\":true");
      assertThat(reset(visitor, token, NEW_PASSWORD).body())
          .as("only once")
          .contains("reset_unknown");

      assertThat(client.status("/api/me")).as("other sessions end").isEqualTo(401);
      assertThat(elsewhere.status("/api/me")).isEqualTo(401);
      assertThat(client.signIn(email, PASSWORD).statusCode()).isEqualTo(401);
      assertThat(client.signIn(email, NEW_PASSWORD).statusCode()).isEqualTo(204);
      assertThat(emails.awaitEmail(email, "Tu contraseña de Fuzz Tienda cambió").email().text())
          .contains("/cuenta/olvide-mi-contrasena");
    }
  }

  @Test
  void theAnswerIsTheSameWithoutAnAccountAndNoEmailGoesOut() throws Exception {
    String nobody = email();
    try (Browser visitor = new Browser(port)) {
      var answer = forgot(visitor, nobody);
      assertThat(answer.statusCode()).isEqualTo(200);
      assertThat(answer.body()).contains("\"emailsOn\":true");
      assertThat(forgot(visitor, "owner@vault.test").body()).contains("\"emailsOn\":true");
      assertThat(emails.to(nobody)).isEmpty();
      assertThat(emails.to("owner@vault.test")).as("his password is in the settings").isEmpty();
      assertThat(forgot(visitor, "no email").body()).contains("email_invalid");
    }
  }

  @Test
  void asksForLinksArePacedAndOnlyTheNewestWorks() throws Exception {
    String email = email();
    try (Browser client = new Browser(port);
        Browser visitor = new Browser(port)) {
      client.signUp(email, PASSWORD);
      forgot(visitor, email);
      String first = token(emails.awaitEmail(email, "Restablece"));
      forgot(visitor, email);
      assertThat(emails.to(email))
          .as("a minute between links")
          .filteredOn(each -> each.email().subject().contains("Restablece"))
          .hasSize(1);

      jdbc.update(
          "update access.password_reset set created_at = created_at - interval '2 minutes'"
              + " where email = ?",
          email);
      emails.sent.clear();
      forgot(visitor, email);
      String second = token(emails.awaitEmail(email, "Restablece"));
      assertThat(reset(visitor, first, NEW_PASSWORD).body()).contains("reset_unknown");
      assertThat(reset(visitor, second, NEW_PASSWORD).statusCode()).isEqualTo(204);
    }
  }

  @Test
  void anExpiredLinkDoesNothing() throws Exception {
    String email = email();
    try (Browser client = new Browser(port);
        Browser visitor = new Browser(port)) {
      client.signUp(email, PASSWORD);
      forgot(visitor, email);
      String token = token(emails.awaitEmail(email, "Restablece"));
      jdbc.update(
          "update access.password_reset set expires_at = now() - interval '1 minute'"
              + " where email = ?",
          email);
      assertThat(reset(visitor, token, NEW_PASSWORD).statusCode()).isEqualTo(404);
      assertThat(client.status("/api/me")).isEqualTo(200);
    }
  }

  @Test
  void aPasswordIsChangedWithTheCurrentOneAndThisSessionGoesOn() throws Exception {
    String email = email();
    try (Browser client = new Browser(port);
        Browser elsewhere = new Browser(port)) {
      client.signUp(email, PASSWORD);
      elsewhere.signIn(email, PASSWORD);

      assertThat(change(client, "wrong password!", NEW_PASSWORD).body())
          .contains("password_wrong");
      assertThat(change(client, PASSWORD, "short").body()).contains("password_too_short");
      assertThat(change(client, PASSWORD, NEW_PASSWORD).statusCode()).isEqualTo(204);

      assertThat(client.status("/api/me")).isEqualTo(200);
      assertThat(elsewhere.status("/api/me")).isEqualTo(401);
      assertThat(elsewhere.signIn(email, NEW_PASSWORD).statusCode()).isEqualTo(204);
      assertThat(emails.awaitEmail(email, "Tu contraseña de Fuzz Tienda cambió")).isNotNull();
    }
    assertThat(change(owner, "vault-dev", NEW_PASSWORD).body())
        .contains("owner_password_from_settings");
  }

  @Test
  void aNewAdminAndADeletedAccountHearOfIt() throws Exception {
    String email = email();
    try (Browser client = new Browser(port)) {
      client.signUp(email, PASSWORD);
      jdbc.update("update access.account set email_verified = true where email = ?", email);
      owner.json("POST", "/api/admins", "{\"email\":\"" + email + "\"}");
      assertThat(emails.awaitEmail(email, "Ya puedes administrar").email().text())
          .contains("/storage");

      owner.delete("/api/admins/" + email);
      client.signIn(email, PASSWORD);
      client.json("DELETE", "/api/me", "");
      assertThat(emails.awaitEmail(email, "se borró")).isNotNull();
    }
  }

  @Test
  void adminsSeeEveryEmailBeforeAnythingIsSent() throws Exception {
    assertThat(owner.get("/api/emails").body())
        .contains("\"accountEmails\":true", "\"orderEmails\":true", "order-shipped");
    var preview = owner.get("/api/emails/previews/order-placed?language=en");
    assertThat(preview.statusCode()).isEqualTo(200);
    assertThat(preview.headers().firstValue("Content-Type")).hasValueSatisfying(type ->
        assertThat(type).startsWith("text/html"));
    assertThat(preview.body()).contains("We received your order FT-1042");
    assertThat(owner.get("/api/emails/previews/reset-password/text").body())
        .startsWith("Restablece tu contraseña de Fuzz Tienda");
    assertThat(owner.get("/api/emails/previews/nothing").statusCode()).isEqualTo(404);
    try (Browser client = new Browser(port)) {
      client.signUp(email(), PASSWORD);
      assertThat(client.status("/api/emails")).isEqualTo(403);
    }
  }

  private static java.net.http.HttpResponse<String> forgot(Browser browser, String email)
      throws Exception {
    return browser.json("POST", "/api/auth/password/forgot", "{\"email\":\"" + email + "\"}");
  }

  private static java.net.http.HttpResponse<String> reset(
      Browser browser, String token, String password) throws Exception {
    return browser.json(
        "POST",
        "/api/auth/password/reset",
        "{\"token\":\"" + token + "\",\"password\":\"" + password + "\"}");
  }

  private static java.net.http.HttpResponse<String> change(
      Browser browser, String current, String password) throws Exception {
    return browser.json(
        "POST",
        "/api/me/password",
        "{\"current\":\"" + current + "\",\"password\":\"" + password + "\"}");
  }
}
