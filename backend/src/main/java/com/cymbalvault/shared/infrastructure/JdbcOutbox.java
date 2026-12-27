package com.cymbalvault.shared.infrastructure;

import com.cymbalvault.shared.application.Outbox;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Repository
class JdbcOutbox implements Outbox {

  record Entry(UUID id, String topic, UUID subjectId, int attempts) {}

  private final JdbcClient jdbc;
  private final Clock clock;

  JdbcOutbox(JdbcClient jdbc, Clock clock) {
    this.jdbc = jdbc;
    this.clock = clock;
  }

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public void add(String topic, UUID subjectId) {
    jdbc.sql(
            """
            insert into messaging.outbox (id, topic, subject_id, created_at, available_at)
            values (:id, :topic, :subject, :now, :now)
            """)
        .param("id", UUID.randomUUID())
        .param("topic", topic)
        .param("subject", subjectId)
        .param("now", utc(clock.instant()))
        .update();
  }

  /**
   * Takes the oldest due entry and hides it until the given time. If this process dies, the entry
   * simply becomes due again. Workers running side by side never get the same one.
   *
   * @param included whether to take only work of these topics, or only the rest
   */
  Optional<Entry> claim(Instant hiddenUntil, Collection<String> topics, boolean included) {
    return jdbc.sql(
            """
            update messaging.outbox set attempts = attempts + 1, available_at = :until
            where id = (
                select id from messaging.outbox
                where failed_at is null and available_at <= :now
                    and (topic = any(:topics)) = :included
                order by available_at, id limit 1
                for update skip locked)
            returning id, topic, subject_id, attempts
            """)
        .param("until", utc(hiddenUntil))
        .param("now", utc(clock.instant()))
        .param("topics", topics.toArray(String[]::new))
        .param("included", included)
        .query(Entry.class)
        .optional();
  }

  void done(Entry entry) {
    jdbc.sql("delete from messaging.outbox where id = :id").param("id", entry.id()).update();
  }

  /** Does nothing when another worker has claimed the entry since. */
  void postpone(Entry entry, Instant until) {
    jdbc.sql(
            """
            update messaging.outbox set available_at = :until
            where id = :id and attempts = :attempts
            """)
        .param("until", utc(until))
        .param("id", entry.id())
        .param("attempts", entry.attempts())
        .update();
  }

  void fail(Entry entry) {
    jdbc.sql("update messaging.outbox set failed_at = :now where id = :id")
        .param("now", utc(clock.instant()))
        .param("id", entry.id())
        .update();
  }

  private static OffsetDateTime utc(Instant instant) {
    return instant.atOffset(ZoneOffset.UTC);
  }
}
