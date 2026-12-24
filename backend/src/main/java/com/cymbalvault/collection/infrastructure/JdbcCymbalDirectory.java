package com.cymbalvault.collection.infrastructure;

import com.cymbalvault.collection.api.CymbalDirectory;
import java.util.Collection;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcCymbalDirectory implements CymbalDirectory {

  private final JdbcClient jdbc;

  JdbcCymbalDirectory(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public Map<UUID, CymbalReference> findAll(Collection<UUID> ids) {
    if (ids.isEmpty()) {
      return Map.of();
    }
    return jdbc
        .sql(
            """
            select c.id, c.archived_at is not null as archived,
              concat(f.name, ' ', m.product_line, ' ', m.name, ' ',
                trim_scale(m.diameter_inches), '″',
                case when c.nickname is not null then concat(' (', c.nickname, ')') end) as name
            from collection.cymbal_asset c
            join collection.cymbal_model m on m.id = c.model_id
            join collection.manufacturer f on f.id = m.manufacturer_id
            where c.id in (:ids)
            """)
        .param("ids", ids)
        .query((rs, _) ->
            new CymbalReference(
                rs.getObject("id", UUID.class), rs.getString("name"), rs.getBoolean("archived")))
        .list()
        .stream()
        .collect(Collectors.toMap(CymbalReference::id, Function.identity()));
  }
}
