package com.cymbalvault.sales.infrastructure;

import com.cymbalvault.sales.domain.Holds;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcHolds implements Holds {

  private final JdbcClient jdbc;

  JdbcHolds(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  /** Always in the same order, so that two orders never wait for each other. */
  @Override
  public void lock(Collection<UUID> cymbalIds) {
    cymbalIds.stream()
        .map(UUID::toString)
        .sorted()
        .forEach(id ->
            jdbc.sql("select 1 from (select pg_advisory_xact_lock(hashtextextended(:key, 0))) l")
                .param("key", "sales.hold:" + id)
                .query(Integer.class)
                .single());
  }

  @Override
  public void add(UUID cymbalId, UUID orderId, Instant now, Instant until) {
    jdbc.sql(
            """
            insert into sales.hold (cymbal_id, order_id, held_at, expires_at)
            values (:cymbal, :order, :now, :until)
            """)
        .param("cymbal", cymbalId)
        .param("order", orderId)
        .param("now", now.atOffset(ZoneOffset.UTC))
        .param("until", until.atOffset(ZoneOffset.UTC))
        .update();
  }

  @Override
  public void removeOf(UUID orderId) {
    jdbc.sql("delete from sales.hold where order_id = :order").param("order", orderId).update();
  }

  @Override
  public Optional<UUID> holderOf(UUID cymbalId) {
    return jdbc.sql("select order_id from sales.hold where cymbal_id = :cymbal")
        .param("cymbal", cymbalId)
        .query(UUID.class)
        .optional();
  }

  @Override
  public Map<UUID, UUID> all() {
    Map<UUID, UUID> holders = new HashMap<>();
    jdbc.sql("select cymbal_id, order_id from sales.hold")
        .query(rs -> {
          holders.put(rs.getObject("cymbal_id", UUID.class), rs.getObject("order_id", UUID.class));
        });
    return holders;
  }
}
