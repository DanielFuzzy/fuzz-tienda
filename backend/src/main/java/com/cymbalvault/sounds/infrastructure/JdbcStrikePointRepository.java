package com.cymbalvault.sounds.infrastructure;

import com.cymbalvault.sounds.domain.StrikePoint;
import com.cymbalvault.sounds.domain.StrikePointRepository;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcStrikePointRepository implements StrikePointRepository {

  private final JdbcClient jdbc;

  JdbcStrikePointRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public Map<UUID, StrikePoint> of(UUID cymbalId) {
    Map<UUID, StrikePoint> found = new HashMap<>();
    jdbc.sql("select * from sounds.strike_point where cymbal_id = :cymbal")
        .param("cymbal", cymbalId)
        .query(rs -> {
          found.put(
              rs.getObject("category_id", UUID.class),
              new StrikePoint(rs.getDouble("x"), rs.getDouble("y")));
        });
    return found;
  }

  @Override
  public void replace(UUID cymbalId, Map<UUID, StrikePoint> points) {
    jdbc.sql("delete from sounds.strike_point where cymbal_id = :cymbal")
        .param("cymbal", cymbalId)
        .update();
    points.forEach((category, point) ->
        jdbc.sql(
                """
                insert into sounds.strike_point (cymbal_id, category_id, x, y)
                values (:cymbal, :category, :x, :y)
                on conflict (cymbal_id, category_id) do update set x = excluded.x, y = excluded.y
                """)
            .param("cymbal", cymbalId)
            .param("category", category)
            .param("x", point.x())
            .param("y", point.y())
            .update());
  }
}
