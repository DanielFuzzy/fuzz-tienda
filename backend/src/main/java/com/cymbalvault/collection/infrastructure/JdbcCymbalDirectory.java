package com.cymbalvault.collection.infrastructure;

import com.cymbalvault.collection.api.CymbalDirectory;
import com.cymbalvault.collection.domain.CymbalType;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcCymbalDirectory implements CymbalDirectory {

  private static final String SELECT =
      """
      select c.id, c.archived_at is not null as archived, m.type, m.diameter_inches, c.weight_grams,
        coalesce(c.weight_source = 'MEASURED', false) as weight_measured,
        concat(f.name, ' ', m.product_line, ' ', m.name, ' ', trim_scale(m.diameter_inches), '″',
          case when c.nickname is not null then concat(' (', c.nickname, ')') end) as name
      from collection.cymbal_asset c
      join collection.cymbal_model m on m.id = c.model_id
      join collection.manufacturer f on f.id = m.manufacturer_id
      """;

  private final JdbcClient jdbc;

  JdbcCymbalDirectory(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public Map<UUID, CymbalReference> findAll(Collection<UUID> ids) {
    return physicalFacts(ids).values().stream()
        .map(PhysicalFacts::cymbal)
        .collect(Collectors.toMap(CymbalReference::id, Function.identity()));
  }

  @Override
  public Map<UUID, PhysicalFacts> physicalFacts(Collection<UUID> ids) {
    if (ids.isEmpty()) {
      return Map.of();
    }
    return jdbc
        .sql(SELECT + " where c.id in (:ids)")
        .param("ids", ids)
        .query((rs, _) ->
            new PhysicalFacts(
                reference(rs),
                rs.getString("type"),
                rs.getBigDecimal("diameter_inches"),
                rs.getObject("weight_grams", Integer.class),
                rs.getBoolean("weight_measured")))
        .list()
        .stream()
        .collect(Collectors.toMap(facts -> facts.cymbal().id(), Function.identity()));
  }

  @Override
  public List<CymbalReference> inCollection() {
    return jdbc.sql(SELECT + " where c.archived_at is null order by name, c.id")
        .query((rs, _) -> reference(rs))
        .list();
  }

  @Override
  public Optional<UUID> modelOf(UUID id) {
    return jdbc.sql("select model_id from collection.cymbal_asset where id = :id")
        .param("id", id)
        .query(UUID.class)
        .optional();
  }

  @Override
  public List<CymbalReference> ofModel(UUID modelId) {
    return jdbc.sql(SELECT + " where c.model_id = :model order by name, c.id")
        .param("model", modelId)
        .query((rs, _) -> reference(rs))
        .list();
  }

  @Override
  public Set<String> types() {
    return Arrays.stream(CymbalType.values()).map(Enum::name).collect(Collectors.toSet());
  }

  private static CymbalReference reference(ResultSet rs) throws SQLException {
    return new CymbalReference(
        rs.getObject("id", UUID.class), rs.getString("name"), rs.getBoolean("archived"));
  }
}
