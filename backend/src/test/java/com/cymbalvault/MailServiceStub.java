package com.cymbalvault;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.DynamicPropertyRegistrar;
import tools.jackson.databind.json.JsonMapper;

/** Speaks the format in which Resend hands out received emails. One email at a time. */
public class MailServiceStub {

  @TestConfiguration(proxyBeanMethods = false)
  public static class Configuration {

    @Bean(destroyMethod = "stop")
    MailServiceStub mailService() throws IOException {
      return new MailServiceStub();
    }

    @Bean
    DynamicPropertyRegistrar mailServiceAddress(MailServiceStub stub) {
      return registry -> {
        registry.add("cymbal-vault.mail.url", stub::address);
        registry.add("cymbal-vault.mail.api-key", () -> "test-key");
        registry.add("cymbal-vault.mail.webhook-secret", () -> "whsec_" + SECRET);
        registry.add("cymbal-vault.mail.address", () -> "purchases@vault.test");
        registry.add("cymbal-vault.mail.approved-senders", () -> "Ana@example.com, @ebay.test");
      };
    }
  }

  private static final String SECRET =
      Base64.getEncoder()
          .encodeToString("a secret for tests only".getBytes(StandardCharsets.UTF_8));

  private record File(String name, byte[] content, boolean inline) {}

  /** Paths that were asked for, each with the key that came along or "null". */
  public final List<String> requests = new CopyOnWriteArrayList<>();

  public volatile int status;
  public volatile String from;
  public volatile String dmarc;
  public volatile String subject;
  public volatile String html;
  private final List<File> files = new CopyOnWriteArrayList<>();
  private final HttpServer server;

  public MailServiceStub() throws IOException {
    reset();
    server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    server.createContext("/", this::reply);
    server.start();
  }

  public void reset() {
    requests.clear();
    files.clear();
    status = 200;
    from = "Ana <ana@example.com>";
    dmarc = "pass";
    subject = "Fwd: Order confirmed";
    html = "<p>Thank you for your purchase</p>";
  }

  public void attach(String name, byte[] content, boolean inline) {
    files.add(new File(name, content, inline));
  }

  /** The headers that prove where an announcement comes from. */
  public static Map<String, String> sign(String body, long epochSecond) throws Exception {
    Mac mac = Mac.getInstance("HmacSHA256");
    mac.init(new SecretKeySpec(Base64.getDecoder().decode(SECRET), "HmacSHA256"));
    byte[] signature =
        mac.doFinal(("msg_1." + epochSecond + "." + body).getBytes(StandardCharsets.UTF_8));
    return Map.of(
        "svix-id",
        "msg_1",
        "svix-timestamp",
        String.valueOf(epochSecond),
        "svix-signature",
        "v1,b2xk v1," + Base64.getEncoder().encodeToString(signature));
  }

  public String address() {
    return "http://127.0.0.1:" + server.getAddress().getPort();
  }

  public void stop() {
    server.stop(0);
  }

  private void reply(HttpExchange exchange) throws IOException {
    String path = exchange.getRequestURI().getPath();
    requests.add(path + " " + exchange.getRequestHeaders().getFirst("Authorization"));
    byte[] content;
    if (path.startsWith("/files/")) {
      content = files.get(Integer.parseInt(path.substring(7))).content();
    } else {
      List<Map<String, Object>> attachments = new ArrayList<>();
      for (File file : files) {
        int number = attachments.size();
        attachments.add(
            Map.of(
                "id",
                "file-" + number,
                "filename",
                file.name(),
                "size",
                file.content().length,
                "content_disposition",
                file.inline() ? "inline" : "attachment",
                "download_url",
                address() + "/files/" + number + "?signature=secret"));
      }
      Object answer =
          path.endsWith("/attachments")
              ? Map.of("object", "list", "has_more", false, "data", attachments)
              : Map.of(
                  "object", "email",
                  "from", from,
                  "subject", subject,
                  "html", html,
                  "authentication", Map.of("spf", "fail", "dkim", "pass", "dmarc", dmarc),
                  "attachments", attachments);
      content = JsonMapper.shared().writeValueAsBytes(answer);
    }
    exchange.sendResponseHeaders(status, content.length);
    exchange.getResponseBody().write(content);
    exchange.close();
  }
}
