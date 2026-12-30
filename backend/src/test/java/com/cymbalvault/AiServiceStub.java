package com.cymbalvault;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.imageio.ImageIO;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.DynamicPropertyRegistrar;
import tools.jackson.databind.json.JsonMapper;

/**
 * Speaks the HTTP formats of OpenAI's Responses and Anthropic's Messages APIs. The answers are
 * written by the tests.
 */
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

  /** For Anthropic. */
  public volatile String stopReason;

  /** For OpenAI, as are the two below. */
  public volatile String responseStatus;

  public volatile String incompleteReason;
  public volatile String errorCode;
  public volatile String answer;

  /** For sorting photos, where it differs from the other answer. */
  public volatile String grouping;

  /** Questions about which way up a photo belongs. They are not among the other requests. */
  public final List<String> orientations = new CopyOnWriteArrayList<>();

  /** Looks at the two pictures of such a question and answers it. Null fails. */
  public volatile Function<List<BufferedImage>, String> upright;

  /** Searches for the weight of a model. They are not among the other requests either. */
  public final List<String> searches = new CopyOnWriteArrayList<>();

  /** The answer to them, and the pages that the search returned. */
  public volatile String weights;

  public volatile List<String> pages;

  /** Searches for the prices of a model, with their answer. They share the pages. */
  public final List<String> priceSearches = new CopyOnWriteArrayList<>();

  public volatile String prices;

  /** Searches for what a new one costs, which only follow when there are too few used ones. */
  public final List<String> newPriceSearches = new CopyOnWriteArrayList<>();

  public volatile String newPrices;
  public volatile int searchStatus;

  /** What painters were asked for, and the picture they return. Null returns none. */
  public final List<String> paintings = new CopyOnWriteArrayList<>();

  public volatile byte[] painted;
  public volatile int paintStatus;

  /** What was said, for speech. */
  public volatile String speech;

  private final HttpServer server;

  public AiServiceStub() throws IOException {
    reset();
    server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    server.createContext("/", this::reply);
    server.start();
  }

  public void reset() {
    requests.clear();
    orientations.clear();
    searches.clear();
    weights = "{\"weights\":[],\"thickness\":\"UNKNOWN\",\"alloy\":\"\"}";
    priceSearches.clear();
    prices = "{\"prices\":[]}";
    newPriceSearches.clear();
    newPrices = "{\"prices\":[]}";
    pages = List.of();
    searchStatus = 200;
    upright = _ -> "{\"marking\":\"\",\"picture\":\"NEITHER\",\"confidence\":\"LOW\"}";
    status = 200;
    stopReason = "end_turn";
    responseStatus = "completed";
    incompleteReason = null;
    errorCode = "some_error";
    answer = "{\"findings\":[]}";
    grouping = null;
    paintings.clear();
    painted = null;
    paintStatus = 200;
    speech = "Todos son de los setenta";
  }

  public String address() {
    return "http://127.0.0.1:" + server.getAddress().getPort();
  }

  public void stop() {
    server.stop(0);
  }

  private void reply(HttpExchange exchange) throws IOException {
    authorization = exchange.getRequestHeaders().getFirst("Authorization");
    String request = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
    if (exchange.getRequestURI().getPath().endsWith("/images/generations")) {
      paintings.add(request);
      exchange.getResponseHeaders().add("x-request-id", "req_1");
      send(
          exchange,
          paintStatus,
          paintStatus != 200
              ? "{\"error\":{\"type\":\"some_error\",\"code\":\"%s\",\"message\":\"Stub\"}}"
                  .formatted(errorCode)
              : painted == null
                  ? "{\"created\":1,\"data\":[]}"
                  : "{\"created\":1,\"data\":[{\"b64_json\":\"%s\"}],\"usage\":{\"total_tokens\":7,\"input_tokens\":3,\"output_tokens\":4}}"
                      .formatted(Base64.getEncoder().encodeToString(painted)));
      return;
    }
    boolean openAi = exchange.getRequestURI().getPath().endsWith("/responses");
    if (openAi && request.contains("Which of these two pictures")) {
      orientations.add(request);
      orient(exchange, request);
      return;
    }
    boolean pricing = request.contains("What are used cymbals of this model offered for");
    boolean pricingNew = request.contains("What does a new cymbal of this model cost");
    if (pricing || pricingNew || request.contains("How much does one cymbal of this model weigh")) {
      List<String> asked = pricing ? priceSearches : pricingNew ? newPriceSearches : searches;
      asked.add(request);
      String found = pricing ? prices : pricingNew ? newPrices : weights;
      send(
          exchange,
          searchStatus,
          searchStatus != 200
              ? "{}"
              : openAi ? openAiSearch(found) : claudeSearch(found, asked.size() > 1));
      return;
    }
    requests.add(request);
    String text = grouping != null && request.contains("Sort these photos") ? grouping : answer;
    String body =
        status != 200
            ? "{\"type\":\"error\",\"error\":{\"type\":\"some_error\",\"code\":\"%s\",\"message\":\"Stub\"}}"
                .formatted(errorCode)
            : exchange.getRequestURI().getPath().endsWith("/audio/transcriptions")
                ? "{\"text\":%s}".formatted(JsonMapper.shared().writeValueAsString(speech))
                : openAi
                    ? openAiAnswer(text)
                    : """
                    {"id":"msg_1","type":"message","role":"assistant","model":"claude-opus-5-6",
                     "content":[{"type":"text","text":%s}],"stop_reason":"%s","stop_sequence":null,
                     "usage":{"input_tokens":1,"output_tokens":1}}
                    """
                        .formatted(JsonMapper.shared().writeValueAsString(text), stopReason);
    send(exchange, status, body);
  }

  private void orient(HttpExchange exchange, String request) throws IOException {
    if (upright == null) {
      send(exchange, 500, "{}");
      return;
    }
    List<BufferedImage> pictures = new ArrayList<>();
    Matcher sent = Pattern.compile("data:image/jpeg;base64,([^\"]+)").matcher(request);
    while (sent.find()) {
      byte[] jpeg = Base64.getDecoder().decode(sent.group(1));
      pictures.add(ImageIO.read(new ByteArrayInputStream(jpeg)));
    }
    send(exchange, 200, openAiAnswer(upright.apply(pictures)));
  }

  private String openAiSearch(String found) {
    String sources =
        JsonMapper.shared()
            .writeValueAsString(
                pages.stream().map(page -> Map.of("type", "url", "url", page)).toList());
    String call =
        "{\"type\":\"web_search_call\",\"id\":\"ws_1\",\"status\":\"completed\",\"action\":"
            + "{\"type\":\"search\",\"query\":\"weight\",\"sources\":"
            + sources
            + "}},";
    return openAiAnswer(found).replace("\"output\":[", "\"output\":[" + call);
  }

  private String claudeSearch(String found, boolean finished) {
    String results =
        JsonMapper.shared()
            .writeValueAsString(
                pages.stream()
                    .map(page ->
                        Map.of(
                            "type", "web_search_result",
                            "url", page,
                            "title", "Any",
                            "encrypted_content", "x"))
                    .toList());
    // The first answer is unfinished, as long searches are.
    String content =
        finished
            ? "{\"type\":\"text\",\"text\":%s}"
                .formatted(JsonMapper.shared().writeValueAsString(found))
            : "{\"type\":\"web_search_tool_result\",\"tool_use_id\":\"srvtoolu_1\",\"content\":%s}"
                .formatted(results);
    return """
    {"id":"msg_1","type":"message","role":"assistant","model":"claude-opus-5-6",
     "content":[%s],"stop_reason":"%s","stop_sequence":null,
     "usage":{"input_tokens":1,"output_tokens":1}}
    """
        .formatted(content, finished ? "end_turn" : "pause_turn");
  }

  private static void send(HttpExchange exchange, int status, String body) throws IOException {
    byte[] content = body.getBytes(StandardCharsets.UTF_8);
    exchange.getResponseHeaders().add("Content-Type", "application/json");
    // Keeps the SDK from repeating the request, so that tests don't wait.
    exchange.getResponseHeaders().add("x-should-retry", "false");
    exchange.sendResponseHeaders(status, content.length);
    exchange.getResponseBody().write(content);
    exchange.close();
  }

  private String openAiAnswer(String text) {
    return """
    {"id":"resp_1","object":"response","created_at":1,"model":"gpt-6.3-astra","status":"%s",
     "error":null,"incomplete_details":%s,"instructions":null,"metadata":{},"tools":[],
     "tool_choice":"auto","parallel_tool_calls":true,"temperature":null,"top_p":null,
     "output":[{"type":"message","id":"msg_1","role":"assistant","status":"%s",
       "content":[%s]}]}
    """
        .formatted(
            responseStatus,
            incompleteReason == null ? "null" : "{\"reason\":\"" + incompleteReason + "\"}",
            responseStatus,
            text == null
                ? "{\"type\":\"refusal\",\"refusal\":\"No\"}"
                : "{\"type\":\"output_text\",\"annotations\":[],\"logprobs\":[],\"text\":"
                    + JsonMapper.shared().writeValueAsString(text)
                    + "}");
  }
}
