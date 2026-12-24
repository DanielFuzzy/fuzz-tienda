package com.cymbalvault;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.DynamicPropertyRegistrar;
import tools.jackson.databind.json.JsonMapper;

/** Speaks the HTTP format of Anthropic's Messages API. The answers are written by the tests. */
public class AiServiceStub {

  @TestConfiguration(proxyBeanMethods = false)
  public static class Configuration {

    @Bean(destroyMethod = "stop")
    AiServiceStub aiService() throws IOException {
      return new AiServiceStub();
    }

    @Bean
    DynamicPropertyRegistrar aiServiceAddress(AiServiceStub stub) {
      return registry -> {
        registry.add("cymbal-vault.ai.url", stub::address);
        registry.add("cymbal-vault.ai.api-key", () -> "test-key");
      };
    }
  }

  public final List<String> requests = new CopyOnWriteArrayList<>();
  public volatile String authorization;
  public volatile int status;
  public volatile String stopReason;
  public volatile String answer;

  private final HttpServer server;

  public AiServiceStub() throws IOException {
    reset();
    server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    server.createContext("/", this::reply);
    server.start();
  }

  public void reset() {
    requests.clear();
    status = 200;
    stopReason = "end_turn";
    answer = "{\"findings\":[]}";
  }

  public String address() {
    return "http://127.0.0.1:" + server.getAddress().getPort();
  }

  public void stop() {
    server.stop(0);
  }

  private void reply(HttpExchange exchange) throws IOException {
    authorization = exchange.getRequestHeaders().getFirst("Authorization");
    requests.add(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
    String body =
        status == 200
            ? """
            {"id":"msg_1","type":"message","role":"assistant","model":"claude-opus-5-6",
             "content":[{"type":"text","text":%s}],"stop_reason":"%s","stop_sequence":null,
             "usage":{"input_tokens":1,"output_tokens":1}}
            """
                .formatted(JsonMapper.shared().writeValueAsString(answer), stopReason)
            : "{\"type\":\"error\",\"error\":{\"type\":\"some_error\",\"message\":\"Stub\"}}";
    byte[] content = body.getBytes(StandardCharsets.UTF_8);
    exchange.getResponseHeaders().add("Content-Type", "application/json");
    // Keeps the SDK from repeating the request, so that tests don't wait.
    exchange.getResponseHeaders().add("x-should-retry", "false");
    exchange.sendResponseHeaders(status, content.length);
    exchange.getResponseBody().write(content);
    exchange.close();
  }
}
