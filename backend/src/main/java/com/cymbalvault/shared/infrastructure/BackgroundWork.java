package com.cymbalvault.shared.infrastructure;

import com.cymbalvault.shared.application.OutboxHandler.Queue;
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
    worker.drain(Queue.QUICK);
  }

  @Scheduled(fixedDelay = 1_000)
  void drainHeavyOutbox() {
    worker.drain(Queue.HEAVY);
  }

  /** Each of them waits for one answer, so a batch of cymbals is read several at a time. */
  @Scheduled(fixedDelay = 1_000)
  @Scheduled(fixedDelay = 1_000, initialDelay = 1)
  @Scheduled(fixedDelay = 1_000, initialDelay = 2)
  @Scheduled(fixedDelay = 1_000, initialDelay = 3)
  void drainWaitingOutbox() {
    worker.drain(Queue.WAITING);
  }

  @Scheduled(fixedDelay = 1_000)
  @Scheduled(fixedDelay = 1_000, initialDelay = 1)
  @Scheduled(fixedDelay = 1_000, initialDelay = 2)
  void drainResearchOutbox() {
    worker.drain(Queue.RESEARCH);
  }
}
