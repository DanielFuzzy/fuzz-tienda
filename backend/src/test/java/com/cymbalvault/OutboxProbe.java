package com.cymbalvault;

import com.cymbalvault.shared.application.OutboxHandler;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;

/** Records what the outbox hands over. Part of every test context, so that there is only one. */
public class OutboxProbe implements OutboxHandler {
  public final List<UUID> handled = new CopyOnWriteArrayList<>();
  public final List<UUID> givenUp = new CopyOnWriteArrayList<>();
  public volatile boolean broken;

  /** One probe for each queue. */
  @TestConfiguration(proxyBeanMethods = false)
  static class Configuration {

    @Bean
    OutboxProbe probe() {
      return new OutboxProbe("probe", Queue.QUICK);
    }

    @Bean
    OutboxProbe slowProbe() {
      return new OutboxProbe("slow-probe", Queue.HEAVY);
    }
  }

  private final String topic;
  private final Queue queue;

  OutboxProbe(String topic, Queue queue) {
    this.topic = topic;
    this.queue = queue;
  }

  @Override
  public String topic() {
    return topic;
  }

  @Override
  public Queue queue() {
    return queue;
  }

  @Override
  public void handle(UUID subjectId) {
    handled.add(subjectId);
    if (broken) {
      throw new IllegalStateException("Broken on purpose");
    }
  }

  @Override
  public void giveUp(UUID subjectId) {
    givenUp.add(subjectId);
  }
}
