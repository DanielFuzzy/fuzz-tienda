package com.cymbalvault.collection.infrastructure;

import com.cymbalvault.collection.api.CymbalModels;
import java.util.Collection;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcCymbalModels implements CymbalModels {

  private final JdbcClient jdbc;

  JdbcCymbalModels(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public Map<UUID, ModelFacts> findAll(Collection<UUID> ids) {
    if (ids.isEmpty()) {
      return Map.of();
    }
    return jdbc
        .sql(
            """
            select m.id, m.type, m.diameter_inches, m.product_line, m.name as model_name,
              f.name as manufacturer,
              concat(f.name, ' ', m.product_line, ' ', m.name, ' ', trim_scale(m.diameter_inches),
                '″') as name
            from collection.cymbal_model m
            join collection.manufacturer f on f.id = m.manufacturer_id
            where m.id in (:ids)
            """)
        .param("ids", ids)
        .query((rs, _) ->
            new ModelFacts(
                rs.getObject("id", UUID.class),
                rs.getString("name"),
                rs.getString("manufacturer"),
                rs.getString("product_line"),
                rs.getString("model_name"),
                rs.getString("type"),
                rs.getBigDecimal("diameter_inches")))
        .list()
        .stream()
        .collect(Collectors.toMap(ModelFacts::id, Function.identity()));
  }
}
