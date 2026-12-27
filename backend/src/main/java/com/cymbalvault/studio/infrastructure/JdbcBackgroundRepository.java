package com.cymbalvault.studio.infrastructure;

import com.cymbalvault.studio.domain.Background;
import com.cymbalvault.studio.domain.Background.Settings;
import com.cymbalvault.studio.domain.BackgroundRepository;
import com.cymbalvault.studio.domain.Light;
import com.cymbalvault.studio.domain.Placement;
import com.cymbalvault.studio.domain.Profile;
import com.cymbalvault.studio.domain.StudioView;
import com.cymbalvault.studio.domain.Variation;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.core.simple.JdbcClient.StatementSpec;
import org.springframework.stereotype.Repository;

@Repository
class JdbcBackgroundRepository implements BackgroundRepository {

  private final JdbcClient jdbc;

  JdbcBackgroundRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public void add(Background background) {
    with(
            background.settings(),
            jdbc.sql(
                """
                insert into studio.background
                    (id, file_id, created_at, name, profiles, views, x, y, size, reference_inches,
                     light, vary_across, vary_down, vary_scale, vary_framing, vary_rotation,
                     enabled)
                values (:id, :file, :createdAt, :name, :profiles, :views, :x, :y, :size, :inches,
                        :light, :across, :down, :scale, :framing, :rotation, :enabled)
                """))
        .param("id", background.id())
        .param("file", background.fileId())
        .param("createdAt", background.createdAt().atOffset(ZoneOffset.UTC))
        .update();
  }

  @Override
  public boolean change(UUID id, Settings settings) {
    return with(
                settings,
                jdbc.sql(
                    """
                    update studio.background set
                        name = :name, profiles = :profiles, views = :views, x = :x, y = :y,
                        size = :size, reference_inches = :inches, light = :light,
                        vary_across = :across, vary_down = :down, vary_scale = :scale,
                        vary_framing = :framing, vary_rotation = :rotation, enabled = :enabled
                    where id = :id
                    """))
            .param("id", id)
            .update()
        == 1;
  }

  @Override
  public Optional<Background> find(UUID id) {
    return jdbc.sql("select * from studio.background where id = :id")
        .param("id", id)
        .query((rs, _) -> background(rs))
        .optional();
  }

  @Override
  public List<Background> all() {
    return jdbc.sql("select * from studio.background order by number")
        .query((rs, _) -> background(rs))
        .list();
  }

  private static StatementSpec with(Settings settings, StatementSpec statement) {
    return statement
        .param("name", settings.name())
        .param("profiles", names(settings.profiles()))
        .param("views", names(settings.views()))
        .param("x", settings.placement().x())
        .param("y", settings.placement().y())
        .param("size", settings.placement().size())
        .param("inches", settings.referenceInches())
        .param("light", settings.light().name())
        .param("across", settings.variation().across())
        .param("down", settings.variation().down())
        .param("scale", settings.variation().scale())
        .param("framing", settings.variation().framing())
        .param("rotation", settings.variation().rotation())
        .param("enabled", settings.enabled());
  }

  private static String[] names(Set<? extends Enum<?>> values) {
    return values.stream().map(Enum::name).sorted().toArray(String[]::new);
  }

  private static <E> Set<E> values(ResultSet rs, String column, Function<String, E> named)
      throws SQLException {
    return Arrays.stream((String[]) rs.getArray(column).getArray())
        .map(named)
        .collect(Collectors.toSet());
  }

  private static Background background(ResultSet rs) throws SQLException {
    return new Background(
        rs.getObject("id", UUID.class),
        rs.getObject("file_id", UUID.class),
        rs.getObject("created_at", OffsetDateTime.class).toInstant(),
        new Settings(
            rs.getString("name"),
            values(rs, "profiles", Profile::valueOf),
            values(rs, "views", StudioView::valueOf),
            new Placement(rs.getDouble("x"), rs.getDouble("y"), rs.getDouble("size")),
            rs.getBigDecimal("reference_inches"),
            Light.valueOf(rs.getString("light")),
            new Variation(
                rs.getDouble("vary_across"),
                rs.getDouble("vary_down"),
                rs.getDouble("vary_scale"),
                rs.getDouble("vary_framing"),
                rs.getDouble("vary_rotation")),
            rs.getBoolean("enabled")));
  }
}
