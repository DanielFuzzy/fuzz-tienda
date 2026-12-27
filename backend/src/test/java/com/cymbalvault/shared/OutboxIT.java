package com.cymbalvault.shared;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cymbalvault.IntegrationTest;
import com.cymbalvault.OutboxProbe;
import com.cymbalvault.shared.application.Outbox;
import com.cymbalvault.shared.application.OutboxHandler.Queue;
import com.cymbalvault.shared.infrastructure.OutboxWorker;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.support.TransactionTemplate;

@IntegrationTest
class OutboxIT {

  @Autowired Outbox outbox;
  @Autowired OutboxWorker worker;
  @Autowired OutboxProbe probe;
  @Autowired OutboxProbe slowProbe;
  @Autowired TransactionTemplate transaction;
  @Autowired JdbcTemplate jdbc;

  @BeforeEach
  void reset() {
    jdbc.execute("truncate messaging.outbox");
    probe.handled.clear();
    slowProbe.handled.clear();
    probe.givenUp.clear();
    probe.broken = false;
  }

  @Test
  void workExistsOnlyIfItsTransactionCommits() {
    transaction.executeWithoutResult(status -> {
      outbox.add("probe", UUID.randomUUID());
      status.setRollbackOnly();
    });
    assertThatThrownBy(() -> outbox.add("probe", UUID.randomUUID()))
        .isInstanceOf(IllegalTransactionStateException.class);
    worker.drain();
    assertThat(probe.handled).isEmpty();
  }

  @Test
  void failedWorkIsRetriedLaterAndFinallyGivenUp() {
    probe.broken = true;
    UUID subject = add();
    worker.drain();
    assertThat(probe.handled).hasSize(1);
    worker.drain();
    assertThat(probe.handled).as("waits before the next attempt").hasSize(1);

    for (int attempt = 2; attempt <= 5; attempt++) {
      makeDue();
      worker.drain();
    }
    assertThat(probe.handled).hasSize(5);
    assertThat(probe.givenUp).containsExactly(subject);
    makeDue();
    worker.drain();
    assertThat(probe.givenUp).hasSize(1);
  }

  @Test
  void workOfACrashedWorkerBecomesDueAgain() {
    UUID subject = add();
    // What a worker leaves behind when the process dies in the middle.
    jdbc.update("update messaging.outbox set attempts = 1, available_at = now() - interval '1 s'");
    worker.drain();
    assertThat(probe.handled).containsExactly(subject);
    assertThat(jdbc.queryForObject("select count(*) from messaging.outbox", Long.class)).isZero();
  }

  @Test
  void workersSideBySideShareTheWork() throws Exception {
    List<UUID> subjects = IntStream.range(0, 40).mapToObj(_ -> add()).toList();
    Callable<Void> drain =
        () -> {
          worker.drain();
          return null;
        };
    try (var pool = Executors.newFixedThreadPool(4)) {
      for (var result : pool.invokeAll(Stream.generate(() -> drain).limit(4).toList())) {
        result.get();
      }
    }
    assertThat(probe.handled).containsExactlyInAnyOrderElementsOf(subjects);
  }

  @Test
  void slowWorkHasItsOwnQueue() {
    UUID slow = add("slow-probe");
    UUID quick = add();
    assertThat(worker.drain(Queue.QUICK)).isTrue();
    assertThat(probe.handled).containsExactly(quick);
    assertThat(slowProbe.handled).as("waits for its own worker").isEmpty();

    assertThat(worker.drain(Queue.HEAVY)).isTrue();
    assertThat(slowProbe.handled).containsExactly(slow);
    assertThat(worker.drain(Queue.HEAVY)).isFalse();
  }

  private UUID add() {
    return add("probe");
  }

  private UUID add(String topic) {
    UUID subject = UUID.randomUUID();
    transaction.executeWithoutResult(_ -> outbox.add(topic, subject));
    return subject;
  }

  private void makeDue() {
    jdbc.update("update messaging.outbox set available_at = now() - interval '1 second'");
  }
}
