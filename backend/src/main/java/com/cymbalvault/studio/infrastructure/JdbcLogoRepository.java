package com.cymbalvault.studio.infrastructure;

import com.cymbalvault.studio.domain.Logo;
import com.cymbalvault.studio.domain.LogoRepository;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** The table also holds backgrounds from before they had one of their own. */
@Repository
class JdbcLogoRepository implements LogoRepository {

  private final JdbcClient jdbc;

  JdbcLogoRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public void add(Logo logo) {
    jdbc.sql(
            """
            insert into studio.look (id, part, file_id, created_at)
            values (:id, 'LOGO', :file, :createdAt)
            """)
        .param("id", logo.id())
        .param("file", logo.fileId())
        .param("createdAt", logo.createdAt().atOffset(ZoneOffset.UTC))
        .update();
  }

  @Override
  public Optional<Logo> find(UUID id) {
    return jdbc.sql("select * from studio.look where id = :id and part = 'LOGO'")
        .param("id", id)
        .query((rs, _) -> logo(rs))
        .optional();
  }

  @Override
  public Optional<Logo> current() {
    return jdbc.sql("select * from studio.look where part = 'LOGO' order by number desc limit 1")
        .query((rs, _) -> logo(rs))
        .optional();
  }

  private static Logo logo(ResultSet rs) throws SQLException {
    return new Logo(
        rs.getObject("id", UUID.class),
        rs.getObject("file_id", UUID.class),
        rs.getObject("created_at", OffsetDateTime.class).toInstant());
  }
}
