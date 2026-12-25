package com.cymbalvault.studio.infrastructure;

import com.cymbalvault.studio.domain.Look;
import com.cymbalvault.studio.domain.LookEntry;
import com.cymbalvault.studio.domain.LookPart;
import com.cymbalvault.studio.domain.LookRepository;
import com.cymbalvault.studio.domain.Placement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcLookRepository implements LookRepository {

  private final JdbcClient jdbc;

  JdbcLookRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public void add(LookEntry entry) {
    Placement placement = entry.placement();
    jdbc.sql(
            """
            insert into studio.look (id, part, file_id, x, y, size, created_at)
            values (:id, :part, :file, :x, :y, :size, :createdAt)
            """)
        .param("id", entry.id())
        .param("part", entry.part().name())
        .param("file", entry.fileId())
        .param("x", placement == null ? null : placement.x())
        .param("y", placement == null ? null : placement.y())
        .param("size", placement == null ? null : placement.size())
        .param("createdAt", entry.createdAt().atOffset(ZoneOffset.UTC))
        .update();
  }

  @Override
  public Optional<LookEntry> find(UUID id) {
    return jdbc.sql("select * from studio.look where id = :id")
        .param("id", id)
        .query((rs, _) -> entry(rs))
        .optional();
  }

  @Override
  public Look current() {
    return new Look(
        jdbc.sql("select distinct on (part) * from studio.look order by part, number desc")
            .query((rs, _) -> entry(rs))
            .list());
  }

  private static LookEntry entry(ResultSet rs) throws SQLException {
    LookPart part = LookPart.valueOf(rs.getString("part"));
    return new LookEntry(
        rs.getObject("id", UUID.class),
        part,
        rs.getObject("file_id", UUID.class),
        part.background()
            ? new Placement(rs.getDouble("x"), rs.getDouble("y"), rs.getDouble("size"))
            : null,
        rs.getObject("created_at", OffsetDateTime.class).toInstant());
  }
}
