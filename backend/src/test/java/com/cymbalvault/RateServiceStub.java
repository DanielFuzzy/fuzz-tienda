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

/**
 * Answers like Frankfurter did on 2026-12-24. Dollar and yen come from the central bank, the peso
 * only from the wider source, and past currencies from neither.
 */
public class RateServiceStub {

  @TestConfiguration(proxyBeanMethods = false)
  public static class Configuration {

    @Bean(destroyMethod = "stop")
    RateServiceStub rateService() throws IOException {
      return new RateServiceStub();
    }

    @Bean
    DynamicPropertyRegistrar rateServiceAddress(RateServiceStub stub) {
      return registry -> registry.add("cymbal-vault.exchange-rates.url", stub::address);
    }
  }

  public final List<String> requests = new CopyOnWriteArrayList<>();
  public volatile boolean down;

  private final HttpServer server;

  RateServiceStub() throws IOException {
    server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    server.createContext("/", this::answer);
    server.start();
  }

  String address() {
    return "http://127.0.0.1:" + server.getAddress().getPort();
  }

  void stop() {
    server.stop(0);
  }

  private void answer(HttpExchange exchange) throws IOException {
    String uri = exchange.getRequestURI().toString();
    requests.add(uri);
    if (down) {
      send(exchange, 503, "{}");
    } else if (uri.startsWith("/v1/") && !uri.contains("ARS") && !uri.contains("DEM")) {
      // Asked for a Sunday, the bank's answer is Friday's.
      send(
          exchange,
          200,
          "{\"base\":\"EUR\",\"date\":\"2024-05-17\",\"rates\":{\"USD\":1.0844,\"JPY\":168.87}}");
    } else if (uri.startsWith("/v2/") && uri.contains("ARS")) {
      send(
          exchange,
          200,
          "[{\"date\":\"2024-05-19\",\"base\":\"EUR\",\"quote\":\"ARS\",\"rate\":964.0}]");
    } else {
      send(exchange, 404, "{\"message\":\"not found\"}");
    }
  }

  private static void send(HttpExchange exchange, int status, String body) throws IOException {
    byte[] content = body.getBytes(StandardCharsets.UTF_8);
    exchange.sendResponseHeaders(status, content.length);
    exchange.getResponseBody().write(content);
    exchange.close();
  }
}
