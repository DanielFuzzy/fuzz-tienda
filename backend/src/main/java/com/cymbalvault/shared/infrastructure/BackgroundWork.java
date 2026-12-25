package com.cymbalvault.shared.infrastructure;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * Turns on every schedule in the application. Tests turn it off and trigger the work themselves.
 */
@Configuration(proxyBeanMethods = false)
@EnableScheduling
@ConditionalOnProperty(
    name = "cymbal-vault.background-work",
    havingValue = "true",
    matchIfMissing = true)
class BackgroundWork {

  private final OutboxWorker worker;

  BackgroundWork(OutboxWorker worker) {
    this.worker = worker;
  }

  @Scheduled(fixedDelay = 1_000)
  void drainOutbox() {
    worker.drain(false);
  }

  @Scheduled(fixedDelay = 1_000)
  void drainSlowOutbox() {
    worker.drain(true);
  }
}
