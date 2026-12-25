package com.cymbalvault;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.DynamicPropertyRegistrar;

/** Speaks the format of the service in the folder "cutout". CI checks the real one by itself. */
public class CutOutServiceStub {

  @TestConfiguration(proxyBeanMethods = false)
  public static class Configuration {

    @Bean(destroyMethod = "stop")
    CutOutServiceStub cutOutService() throws IOException {
      return new CutOutServiceStub();
    }

    @Bean
    DynamicPropertyRegistrar cutOutServiceAddress(CutOutServiceStub stub) {
      return registry -> {
        registry.add("cymbal-vault.cut-out.url", stub::address);
        registry.add("cymbal-vault.cut-out.token", () -> "test-token");
      };
    }
  }

  public static final byte[] MASK = "a mask".getBytes(StandardCharsets.UTF_8);
  public static final byte[] PREVIEW = "a preview".getBytes(StandardCharsets.UTF_8);

  public final List<byte[]> pictures = new CopyOnWriteArrayList<>();
  public volatile String authorization;
  public volatile int status;
  public volatile String problem;
  private volatile String facts;

  private final HttpServer server;

  public CutOutServiceStub() throws IOException {
    reset();
    server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    server.createContext("/cut-out", this::reply);
    server.start();
  }

  public void reset() {
    pictures.clear();
    status = 200;
    problem = "Stub";
    wholeCymbal(0.99);
  }

  public void wholeCymbal(double roundness) {
    facts =
        "\"subjectShare\":0.64,\"rimInSight\":0.93,\"roundness\":"
            + roundness
            + ",\"holeFound\":true";
  }

  public void closeUp() {
    facts = "\"subjectShare\":0.58,\"rimInSight\":null,\"roundness\":null,\"holeFound\":false";
  }

  public void nothing() {
    facts = "\"subjectShare\":0.001,\"rimInSight\":null,\"roundness\":null,\"holeFound\":false";
  }

  public String address() {
    return "http://127.0.0.1:" + server.getAddress().getPort();
  }

  public void stop() {
    server.stop(0);
  }

  private void reply(HttpExchange exchange) throws IOException {
    authorization = exchange.getRequestHeaders().getFirst("Authorization");
    pictures.add(exchange.getRequestBody().readAllBytes());
    String body =
        status == 200
            ? """
            {"width":1206,"height":1204,%s,"edgeWidth":1.3,"fingerprint":"f1f0e2decece8f1f",
             "mask":"%s","preview":"%s"}
            """
                .formatted(facts, encode(MASK), encode(PREVIEW))
            : "{\"detail\":\"" + problem + "\"}";
    byte[] content = body.getBytes(StandardCharsets.UTF_8);
    exchange.sendResponseHeaders(status, content.length);
    exchange.getResponseBody().write(content);
    exchange.close();
  }

  private static String encode(byte[] content) {
    return Base64.getEncoder().encodeToString(content);
  }
}
