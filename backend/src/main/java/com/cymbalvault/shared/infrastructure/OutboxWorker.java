package com.cymbalvault.shared.infrastructure;

import com.cymbalvault.shared.application.OutboxHandler;
import com.cymbalvault.shared.application.OutboxHandler.Queue;
import com.cymbalvault.shared.infrastructure.JdbcOutbox.Entry;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/** Works through the outbox. Safe to be called by several threads at once. */
@Component
public class OutboxWorker {

  static final int MAX_ATTEMPTS = 5;

  /** Longer than any handler may take, or a slow entry would be handled twice at once. */
  private static final Duration LEASE = Duration.ofMinutes(15);

  private static final Logger log = LoggerFactory.getLogger(OutboxWorker.class);

  private final JdbcOutbox outbox;
  private final Map<String, OutboxHandler> handlers;
  private final Map<Queue, List<String>> topics;
  private final Clock clock;

  OutboxWorker(JdbcOutbox outbox, List<OutboxHandler> handlers, Clock clock) {
    this.outbox = outbox;
    this.handlers =
        handlers.stream().collect(Collectors.toMap(OutboxHandler::topic, Function.identity()));
    this.topics =
        handlers.stream()
            .collect(
                Collectors.groupingBy(
                    OutboxHandler::queue,
                    Collectors.mapping(OutboxHandler::topic, Collectors.toList())));
    this.clock = clock;
  }

  /** Handles everything that is due now, also what the work of one queue leaves for another. */
  public void drain() {
    boolean any;
    do {
      any = false;
      for (Queue queue : Queue.values()) {
        any |= drain(queue);
      }
    } while (any);
  }

  /**
   * Handles everything that is due now in one of the queues.
   *
   * @return whether there was anything
   */
  public boolean drain(Queue queue) {
    boolean any = false;
    Optional<Entry> next;
    while ((next = claim(queue)).isPresent()) {
      handle(next.get());
      any = true;
    }
    return any;
  }

  /** A topic that nothing handles is quickly found to be broken, so it goes with the quick ones. */
  private Optional<Entry> claim(Queue queue) {
    Instant hiddenUntil = clock.instant().plus(LEASE);
    if (queue != Queue.QUICK) {
      return outbox.claim(hiddenUntil, topics.getOrDefault(queue, List.of()), true);
    }
    List<String> others =
        handlers.values().stream()
            .filter(each -> each.queue() != Queue.QUICK)
            .map(OutboxHandler::topic)
            .toList();
    return outbox.claim(hiddenUntil, others, false);
  }

  private void handle(Entry entry) {
    try {
      OutboxHandler handler = handlers.get(entry.topic());
      if (handler == null) {
        throw new IllegalStateException("Nothing handles this topic");
      }
      if (entry.attempts() > MAX_ATTEMPTS) {
        handler.giveUp(entry.subjectId());
        outbox.fail(entry);
        return;
      }
      handler.handle(entry.subjectId());
      outbox.done(entry);
    } catch (RuntimeException exception) {
      log.warn(
          "{} {} failed, attempt {}",
          entry.topic(),
          entry.subjectId(),
          entry.attempts(),
          exception);
      // 10 seconds, 20, 40 and so on, up to 5 minutes. The last failure leads straight to giving
      // up.
      Duration pause =
          entry.attempts() == MAX_ATTEMPTS
              ? Duration.ZERO
              : Duration.ofSeconds(Math.min(300, 5L << Math.min(entry.attempts(), 10)));
      outbox.postpone(entry, clock.instant().plus(pause));
    }
  }
}
