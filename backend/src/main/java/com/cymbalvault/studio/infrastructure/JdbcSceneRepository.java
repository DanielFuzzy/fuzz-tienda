package com.cymbalvault.studio.infrastructure;

import com.cymbalvault.studio.domain.Scene;
import com.cymbalvault.studio.domain.Scene.Origin;
import com.cymbalvault.studio.domain.SceneRepository;
import com.cymbalvault.studio.domain.ShootStyle;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcSceneRepository implements SceneRepository {

  private final JdbcClient jdbc;

  JdbcSceneRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public void add(Scene scene) {
    jdbc.sql(
            """
            insert into studio.scene (id, style, origin, provider, model, generation_id,
                prompt_version, prompt, checksum, created_at, created_by)
            values (:id, :style, :origin, :provider, :model, :generation, :promptVersion, :prompt,
                :checksum, :createdAt, :createdBy)
            on conflict (id) do nothing
            """)
        .param("id", scene.id())
        .param("style", scene.style().name())
        .param("origin", scene.origin().name())
        .param("provider", scene.provider())
        .param("model", scene.model())
        .param("generation", scene.generationId())
        .param("promptVersion", scene.promptVersion())
        .param("prompt", scene.prompt())
        .param("checksum", scene.checksum())
        .param("createdAt", scene.createdAt().atOffset(ZoneOffset.UTC))
        .param("createdBy", scene.createdBy())
        .update();
  }

  @Override
  public Optional<Scene> find(UUID id) {
    return jdbc.sql("select * from studio.scene where id = :id")
        .param("id", id)
        .query((rs, _) -> scene(rs))
        .optional();
  }

  @Override
  public List<Scene> all() {
    return jdbc.sql("select * from studio.scene where not retired order by created_at desc, id")
        .query((rs, _) -> scene(rs))
        .list();
  }

  private static Scene scene(ResultSet rs) throws SQLException {
    return new Scene(
        rs.getObject("id", UUID.class),
        ShootStyle.valueOf(rs.getString("style")),
        Origin.valueOf(rs.getString("origin")),
        rs.getString("provider"),
        rs.getString("model"),
        rs.getString("generation_id"),
        rs.getObject("prompt_version", Integer.class),
        rs.getString("prompt"),
        rs.getString("checksum"),
        rs.getObject("created_at", OffsetDateTime.class).toInstant(),
        rs.getString("created_by"));
  }
}
