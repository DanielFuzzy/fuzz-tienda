package com.cymbalvault.email.infrastructure;

import com.cymbalvault.email.application.Outgoing;
import com.cymbalvault.email.application.Rendered;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse.BodyHandlers;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * Sends through Resend, with the key that also receives the emails about purchases. Off while the
 * key is missing. Addresses never go into the log.
 */
@Component
class ResendOutgoing implements Outgoing {

  private static final Logger log = LoggerFactory.getLogger(ResendOutgoing.class);

  private final String apiKey;
  private final URI url;
  private final JsonMapper json;
  private final HttpClient client =
      HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

  ResendOutgoing(
      @Value("${cymbal-vault.mail.api-key:}") String apiKey,
      @Value("${cymbal-vault.mail.url:https://api.resend.com}") URI url,
      JsonMapper json) {
    this.apiKey = apiKey == null ? "" : apiKey.strip();
    this.url = url;
    this.json = json;
  }

  @Override
  public boolean on() {
    return !apiKey.isEmpty() && !apiKey.equals("change-me");
  }

  @Override
  public boolean deliver(String from, String to, String replyTo, Rendered email) {
    if (!on()) {
      return false;
    }
    Map<String, Object> message = new LinkedHashMap<>();
    message.put("from", from);
    message.put("to", List.of(to));
    if (replyTo != null && !replyTo.isBlank()) {
      message.put("reply_to", replyTo);
    }
    message.put("subject", email.subject());
    message.put("html", email.html());
    message.put("text", email.text());
    try {
      var response =
          client.send(
              HttpRequest.newBuilder(url.resolve("/emails"))
                  .timeout(Duration.ofSeconds(20))
                  .header("Authorization", "Bearer " + apiKey)
                  .header("Content-Type", "application/json")
                  .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(message)))
                  .build(),
              BodyHandlers.discarding());
      if (response.statusCode() / 100 != 2) {
        log.warn("Resend refused an email with status {}", response.statusCode());
        return false;
      }
      return true;
    } catch (IOException exception) {
      log.warn("Could not send an email", exception);
      return false;
    } catch (InterruptedException exception) {
      Thread.currentThread().interrupt();
      return false;
    }
  }
}
