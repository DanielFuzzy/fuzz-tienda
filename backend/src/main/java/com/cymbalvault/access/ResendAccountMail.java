package com.cymbalvault.access;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse.BodyHandlers;
import java.time.Duration;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.util.HtmlUtils;
import tools.jackson.databind.json.JsonMapper;

/**
 * Sends through Resend, with the key that already receives the emails about purchases. Off until
 * {@code CYMBAL_ACCOUNT_MAIL_FROM} and that key are set: then nothing goes out, and password
 * accounts stay unconfirmed.
 */
@Component
class ResendAccountMail implements AccountMail {

  private static final Logger log = LoggerFactory.getLogger(ResendAccountMail.class);

  private final AccountProperties properties;
  private final String apiKey;
  private final URI url;
  private final JsonMapper json;
  private final HttpClient client =
      HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

  ResendAccountMail(
      AccountProperties properties,
      @Value("${cymbal-vault.mail.api-key:}") String apiKey,
      @Value("${cymbal-vault.mail.url:https://api.resend.com}") URI url,
      JsonMapper json) {
    this.properties = properties;
    this.apiKey = apiKey == null ? "" : apiKey.strip();
    this.url = url;
    this.json = json;
  }

  boolean enabled() {
    return properties.mailEnabled() && !apiKey.isEmpty() && !apiKey.equals("change-me");
  }

  @Override
  public boolean sendConfirmation(String to, String name, String language, String link) {
    if (!enabled()) {
      log.info("Sending emails is off, so no confirmation went out, see docs/deployment.md");
      return false;
    }
    boolean spanish = !"en".equals(language);
    String subject =
        spanish ? "Confirma tu correo en Fuzz Tienda" : "Confirm your email at Fuzz Tienda";
    String greeting = spanish ? "Hola" : "Hello";
    String body =
        spanish
            ? "Para confirmar tu correo, abre este enlace. Vale por dos días."
            : "To confirm your email, open this link. It works for two days.";
    String html =
        "<p>%s %s,</p><p>%s</p><p><a href=\"%s\">%s</a></p>"
            .formatted(
                greeting,
                HtmlUtils.htmlEscape(name),
                body,
                HtmlUtils.htmlEscape(link),
                HtmlUtils.htmlEscape(link));
    String text = "%s %s,\n\n%s\n\n%s\n".formatted(greeting, name, body, link);
    try {
      String request =
          json.writeValueAsString(
              Map.of(
                  "from",
                  properties.mailFrom().strip(),
                  "to",
                  new String[] {to},
                  "subject",
                  subject,
                  "html",
                  html,
                  "text",
                  text));
      var response =
          client.send(
              HttpRequest.newBuilder(url.resolve("/emails"))
                  .timeout(Duration.ofSeconds(20))
                  .header("Authorization", "Bearer " + apiKey)
                  .header("Content-Type", "application/json")
                  .POST(HttpRequest.BodyPublishers.ofString(request))
                  .build(),
              BodyHandlers.discarding());
      if (response.statusCode() / 100 != 2) {
        log.warn("Resend refused a confirmation email with status {}", response.statusCode());
        return false;
      }
      return true;
    } catch (IOException exception) {
      log.warn("Could not send a confirmation email", exception);
      return false;
    } catch (InterruptedException exception) {
      Thread.currentThread().interrupt();
      return false;
    }
  }
}
