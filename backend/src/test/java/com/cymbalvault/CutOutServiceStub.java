package com.cymbalvault;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import javax.imageio.ImageIO;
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

  /** Two cymbals, together 1.6 times as wide as one of them. */
  public void pair() {
    facts =
        """
        "subjectShare":0.4,"rimInSight":0.97,"roundness":0.99,"holeFound":true,"rimDiameter":600,
        "subjectWidth":960,"subjectHeight":620,"brightness":0.5,"sizeRatio":1.0,"leftOut":0.01,
        "parts":"%s"
        """
            .formatted(encode(PREVIEW));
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
            {"width":1206,"height":1204,"pair":%s,%s,"edgeWidth":1.3,"fingerprint":"f1f0e2decece8f1f",
             "mask":"%s","preview":"%s"}
            """
                .formatted(
                    exchange.getRequestURI().getQuery() != null,
                    facts,
                    encode(mask(pictures.getLast())),
                    encode(PREVIEW))
            : "{\"detail\":\"" + problem + "\"}";
    byte[] content = body.getBytes(StandardCharsets.UTF_8);
    exchange.sendResponseHeaders(status, content.length);
    exchange.getResponseBody().write(content);
    exchange.close();
  }

  /** As large as the photo, with a disc in the middle. */
  private static byte[] mask(byte[] photo) throws IOException {
    BufferedImage received = ImageIO.read(new ByteArrayInputStream(photo));
    int width = received.getWidth();
    int height = received.getHeight();
    BufferedImage mask = new BufferedImage(width, height, BufferedImage.TYPE_BYTE_GRAY);
    Graphics2D pen = mask.createGraphics();
    int size = Math.min(width, height) * 8 / 10;
    pen.fillOval((width - size) / 2, (height - size) / 2, size, size);
    pen.dispose();
    ByteArrayOutputStream png = new ByteArrayOutputStream();
    ImageIO.write(mask, "png", png);
    return png.toByteArray();
  }

  private static String encode(byte[] content) {
    return Base64.getEncoder().encodeToString(content);
  }
}
