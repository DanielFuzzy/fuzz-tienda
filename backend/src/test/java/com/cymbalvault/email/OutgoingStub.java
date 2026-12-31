package com.cymbalvault.email;

import com.cymbalvault.email.application.Outgoing;
import com.cymbalvault.email.application.Rendered;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.test.context.DynamicPropertyRegistrar;

/**
 * The mail service, keeping what it is handed. Off unless a test switches it on, so that the rest
 * of the tests see the application as it is before sending is set up.
 */
public class OutgoingStub implements Outgoing {

  public static final String FROM = "Fuzz Tienda <cuentas@vault.test>";

  public static final String SHOP = "owner@vault.test";

  public record Sent(String from, String to, String replyTo, Rendered email) {}

  public final List<Sent> sent = new CopyOnWriteArrayList<>();

  private volatile boolean on;

  @Override
  public boolean on() {
    return on;
  }

  @Override
  public boolean deliver(String from, String to, String replyTo, Rendered email) {
    sent.add(new Sent(from, to, replyTo, email));
    return true;
  }

  public void switchOn(boolean on) {
    this.on = on;
    sent.clear();
  }

  /** Waits for an email to this address whose subject contains the words, since many go later. */
  public Sent awaitEmail(String to, String subject) throws InterruptedException {
    Instant end = Instant.now().plus(Duration.ofSeconds(10));
    while (Instant.now().isBefore(end)) {
      for (Sent each : sent) {
        if (each.to().equals(to) && each.email().subject().contains(subject)) {
          return each;
        }
      }
      Thread.sleep(50);
    }
    throw new AssertionError("No email \"" + subject + "\" went out");
  }

  /** The emails to this address so far, after waiting a moment for those that go later. */
  public List<Sent> to(String address) throws InterruptedException {
    Thread.sleep(300);
    return sent.stream().filter(each -> each.to().equals(address)).toList();
  }

  @TestConfiguration(proxyBeanMethods = false)
  public static class Configuration {

    @Bean
    @Primary
    OutgoingStub outgoingStub() {
      return new OutgoingStub();
    }

    @Bean
    DynamicPropertyRegistrar emailSender() {
      return registry -> {
        registry.add("cymbal-vault.email.account-from", () -> FROM);
        registry.add("cymbal-vault.email.shop-inbox", () -> SHOP);
      };
    }
  }
}
