package com.cymbalvault;

import com.stripe.net.Webhook;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.DynamicPropertyRegistrar;
import tools.jackson.databind.json.JsonMapper;

/**
 * Speaks the part of Stripe's API that Checkout needs, and signs its announcements like Stripe. The
 * tests play the customer on the payment page.
 */
public class StripeStub {

  public static final String SECRET = "whsec_only_for_tests";

  @TestConfiguration(proxyBeanMethods = false)
  public static class Configuration {

    @Bean(destroyMethod = "stop")
    StripeStub stripe() throws IOException {
      return new StripeStub();
    }

    @Bean
    DynamicPropertyRegistrar stripeAddress(StripeStub stub) {
      return registry -> {
        registry.add("cymbal-vault.stripe.url", stub::address);
        // Made up. With live keys, customers can pay too.
        registry.add("cymbal-vault.stripe.secret-key", () -> "sk_live_" + "stub");
        registry.add("cymbal-vault.stripe.webhook-secret", () -> SECRET);
        registry.add("cymbal-vault.stripe.live-approved", () -> "true");
        registry.add("cymbal-vault.stripe.tax", () -> "true");
        registry.add("cymbal-vault.stripe.countries", () -> "mx, US");
      };
    }
  }

  /** What each payment page was asked for, as the fields of the form. The latest is the last. */
  public final List<Map<String, String>> pages = new CopyOnWriteArrayList<>();

  public final List<String> keys = new CopyOnWriteArrayList<>();
  public final List<String> closed = new CopyOnWriteArrayList<>();

  /** Refuses everything while set. */
  public volatile boolean down;

  private final Map<String, Map<String, Object>> sessions = new ConcurrentHashMap<>();
  private final Map<String, String> byKey = new ConcurrentHashMap<>();

  /** By what they are about and their own id. */
  private final Map<String, Map<String, Object>> refunds = new ConcurrentHashMap<>();

  private final Map<String, Map<String, Object>> disputes = new ConcurrentHashMap<>();
  private final HttpServer server;

  public StripeStub() throws IOException {
    server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
    server.createContext("/v1/checkout/sessions", this::reply);
    server.createContext("/v1/refunds", exchange -> list(exchange, refunds));
    server.createContext("/v1/disputes", exchange -> list(exchange, disputes));
    server.start();
  }

  public void reset() {
    pages.clear();
    keys.clear();
    closed.clear();
    sessions.clear();
    byKey.clear();
    refunds.clear();
    disputes.clear();
    down = false;
  }

  public String address() {
    return "http://127.0.0.1:" + server.getAddress().getPort();
  }

  public void stop() {
    server.stop(0);
  }

  /** The customer has paid with a card. */
  public void pay(String session) {
    finish(session, "complete", "paid", "succeeded");
  }

  /** The customer has chosen to pay in cash at a shop. */
  public void promise(String session) {
    finish(session, "complete", "unpaid", "requires_action");
  }

  /** The cash never came. */
  public void breakPromise(String session) {
    finish(session, "complete", "unpaid", "requires_payment_method");
  }

  public void runOut(String session) {
    finish(session, "expired", "unpaid", null);
  }

  public void change(String session, String field, Object value) {
    sessions.get(session).put(field, value);
  }

  /** The owner gives money back in Stripe, or what became of it changes. */
  public void refund(String id, String payment, long cents, String status) {
    refunds.put(id, money("refund", id, payment, cents, status));
  }

  /** The customer's bank takes the payment back, or decides on it. */
  public void dispute(String id, String payment, String status) {
    disputes.put(id, money("dispute", id, payment, 1, status));
  }

  /** An announcement about money that goes back. */
  public static String moneyEvent(String id, String type, String object, String payment) {
    return announcement(id, type, money(object, "about_" + id, payment, 1, "pending"));
  }

  private static Map<String, Object> money(
      String object, String id, String payment, long cents, String status) {
    return Map.of(
        "id", id, "object", object, "payment_intent", payment, "amount", cents, "status", status);
  }

  private void list(HttpExchange exchange, Map<String, Map<String, Object>> all)
      throws IOException {
    String query = exchange.getRequestURI().getQuery();
    if (down) {
      answer(exchange, 402, Map.of("error", Map.of("type", "api_error", "code", "broken")));
      return;
    }
    List<Map<String, Object>> found =
        all.values().stream()
            .filter(each -> query.contains("payment_intent=" + each.get("payment_intent")))
            .toList();
    answer(exchange, 200, Map.of("object", "list", "has_more", false, "data", found));
  }

  /** An announcement about a payment page as it is now. */
  public String event(String id, String type, String session) {
    Map<String, Object> page = new LinkedHashMap<>(sessions.get(session));
    if (page.get("payment_intent") instanceof Map<?, ?> payment) {
      page.put("payment_intent", payment.get("id"));
    }
    return announcement(id, type, page);
  }

  private static String announcement(String id, String type, Map<String, Object> about) {
    return JsonMapper.shared()
        .writeValueAsString(
            Map.of(
                "id",
                id,
                "object",
                "event",
                // Of another year than the library's, as with an older account.
                "api_version",
                "2024-06-20",
                "created",
                1_790_000_000,
                "type",
                type,
                "data",
                Map.of("object", about)));
  }

  public static String signature(String body) throws Exception {
    return Webhook.Signature.generateSignatureHeader(body, SECRET);
  }

  private void finish(String session, String status, String payment, String intent) {
    Map<String, Object> page = sessions.get(session);
    page.put("status", status);
    page.put("payment_status", payment);
    page.put("url", null);
    if (intent != null) {
      page.put(
          "payment_intent",
          Map.of("id", "pi_" + session, "object", "payment_intent", "status", intent));
      page.put(
          "customer_details",
          Map.of("email", "typed@example.com", "name", "Typed Name", "phone", "+525500000000"));
      page.put(
          "collected_information",
          Map.of(
              "shipping_details",
              Map.of(
                  "name",
                  "Ana Buyer",
                  "address",
                  Map.of(
                      "line1",
                      "Calle Uno 1",
                      "postal_code",
                      "06000",
                      "city",
                      "Ciudad de México",
                      "state",
                      "CDMX",
                      "country",
                      "MX"))));
    }
  }

  private void reply(HttpExchange exchange) throws IOException {
    String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
    String[] path = exchange.getRequestURI().getPath().split("/");
    if (down) {
      // Not one of those that the library tries again.
      answer(exchange, 402, Map.of("error", Map.of("type", "api_error", "code", "broken")));
    } else if (path.length == 4) {
      answer(exchange, 200, create(exchange.getRequestHeaders().getFirst("Idempotency-Key"), body));
    } else if (path.length == 5) {
      answer(exchange, 200, sessions.get(path[4]));
    } else if ("open".equals(sessions.get(path[4]).get("status"))) {
      closed.add(path[4]);
      runOut(path[4]);
      answer(exchange, 200, sessions.get(path[4]));
    } else {
      answer(
          exchange,
          400,
          Map.of("error", Map.of("type", "invalid_request_error", "message", "Not open")));
    }
  }

  private synchronized Map<String, Object> create(String key, String body) {
    if (byKey.containsKey(key)) {
      return sessions.get(byKey.get(key));
    }
    Map<String, String> form = new HashMap<>();
    for (String pair : body.split("&")) {
      String[] parts = pair.split("=", 2);
      form.put(decoded(parts[0]), decoded(parts[1]));
    }
    boolean taxed = "true".equals(form.get("automatic_tax[enabled]"));
    long total = 0;
    for (int i = 0; form.containsKey("line_items[" + i + "][quantity]"); i++) {
      total += Long.parseLong(form.get("line_items[" + i + "][price_data][unit_amount]"));
    }
    String id = "cs_" + key;
    Map<String, Object> session = new LinkedHashMap<>();
    session.put("id", id);
    session.put("object", "checkout.session");
    session.put("url", "https://checkout.stripe.test/" + id);
    session.put("status", "open");
    session.put("payment_status", "unpaid");
    session.put("amount_total", total);
    // As in Mexico, 16 % within the price.
    session.put("total_details", Map.of("amount_tax", taxed ? total * 16 / 116 : 0));
    session.put(
        "automatic_tax",
        taxed ? Map.of("enabled", true, "status", "complete") : Map.of("enabled", false));
    session.put("currency", form.get("line_items[0][price_data][currency]"));
    session.put("metadata", Map.of("order_id", form.get("metadata[order_id]")));
    sessions.put(id, session);
    byKey.put(key, id);
    keys.add(key);
    pages.add(form);
    return session;
  }

  private static String decoded(String text) {
    return URLDecoder.decode(text, StandardCharsets.UTF_8);
  }

  private static void answer(HttpExchange exchange, int status, Object content) throws IOException {
    byte[] bytes = JsonMapper.shared().writeValueAsBytes(content);
    exchange.getResponseHeaders().set("Content-Type", "application/json");
    exchange.sendResponseHeaders(status, bytes.length);
    exchange.getResponseBody().write(bytes);
    exchange.close();
  }
}
