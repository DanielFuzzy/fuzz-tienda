package com.cymbalvault.email.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;

import com.cymbalvault.email.application.Rendered;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class ResendOutgoingTest {

  private final AtomicReference<String> body = new AtomicReference<>();
  private final AtomicReference<String> key = new AtomicReference<>();
  private final AtomicInteger status = new AtomicInteger(200);
  private HttpServer server;
  private URI url;

  @BeforeEach
  void start() throws Exception {
    server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    server.createContext(
        "/emails",
        exchange -> {
          body.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
          key.set(exchange.getRequestHeaders().getFirst("Authorization"));
          byte[] answer = "{\"id\":\"1\"}".getBytes(StandardCharsets.UTF_8);
          exchange.sendResponseHeaders(status.get(), answer.length);
          exchange.getResponseBody().write(answer);
          exchange.close();
        });
    server.start();
    url = URI.create("http://127.0.0.1:" + server.getAddress().getPort());
  }

  @AfterEach
  void stop() {
    server.stop(0);
  }

  @Test
  void handsTheEmailToResend() {
    ResendOutgoing outgoing = new ResendOutgoing("re_key", url, JsonMapper.shared());
    assertThat(outgoing.on()).isTrue();
    assertThat(
            outgoing.deliver(
                "Fuzz Tienda <cuentas@fuzztienda.com>",
                "ana@example.com",
                "hola@fuzztienda.com",
                new Rendered("Hola", "<p>Hola</p>", "Hola")))
        .isTrue();
    JsonNode sent = JsonMapper.shared().readTree(body.get());
    assertThat(key.get()).isEqualTo("Bearer re_key");
    assertThat(sent.get("from").asString()).isEqualTo("Fuzz Tienda <cuentas@fuzztienda.com>");
    assertThat(sent.get("to").get(0).asString()).isEqualTo("ana@example.com");
    assertThat(sent.get("reply_to").asString()).isEqualTo("hola@fuzztienda.com");
    assertThat(sent.get("subject").asString()).isEqualTo("Hola");
    assertThat(sent.get("html").asString()).isEqualTo("<p>Hola</p>");
    assertThat(sent.get("text").asString()).isEqualTo("Hola");
  }

  @Test
  void withoutAnswersAddressThereIsNoReplyTo() {
    new ResendOutgoing("re_key", url, JsonMapper.shared())
        .deliver("a@fuzztienda.com", "b@example.com", "", new Rendered("s", "h", "t"));
    assertThat(JsonMapper.shared().readTree(body.get()).has("reply_to")).isFalse();
  }

  @Test
  void aRefusalIsReportedAndNoKeyMeansOff() {
    status.set(422);
    assertThat(
            new ResendOutgoing("re_key", url, JsonMapper.shared())
                .deliver("a@fuzztienda.com", "b@example.com", "", new Rendered("s", "h", "t")))
        .isFalse();
    ResendOutgoing off = new ResendOutgoing("change-me", url, JsonMapper.shared());
    assertThat(off.on()).isFalse();
    assertThat(off.deliver("a@fuzztienda.com", "b@example.com", "", new Rendered("s", "h", "t")))
        .isFalse();
  }
}
