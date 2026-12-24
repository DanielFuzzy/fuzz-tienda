package com.cymbalvault.storage.infrastructure;

import com.cymbalvault.storage.application.PlacementHistory;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcPlacementHistory implements PlacementHistory {

  private static final String SELECT =
      """
      select p.cymbal_id, u.name as unit_name, s.name as stack_name, p.placed_at, p.ended_at
      from storage.placement p
      join storage.stack s on s.id = p.stack_id
      join storage.unit u on u.id = s.unit_id
      """;

  private final JdbcClient jdbc;

  JdbcPlacementHistory(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public List<Placement> of(UUID cymbalId) {
    return jdbc.sql(SELECT + " where p.cymbal_id = :id order by p.placed_at desc")
        .param("id", cymbalId)
        .query(JdbcPlacementHistory::placement)
        .list();
  }

  @Override
  public List<Placement> latest(int count) {
    return jdbc.sql(
            SELECT + " where p.ended_at is null order by p.placed_at desc, p.id limit :count")
        .param("count", count)
        .query(JdbcPlacementHistory::placement)
        .list();
  }

  private static Placement placement(ResultSet rs, int row) throws SQLException {
    return new Placement(
        rs.getObject("cymbal_id", UUID.class),
        rs.getString("unit_name"),
        rs.getString("stack_name"),
        instant(rs, "placed_at"),
        instant(rs, "ended_at"));
  }

  private static Instant instant(ResultSet rs, String column) throws SQLException {
    OffsetDateTime value = rs.getObject(column, OffsetDateTime.class);
    return value == null ? null : value.toInstant();
  }
}
