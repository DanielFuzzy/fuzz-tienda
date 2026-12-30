package com.cymbalvault.collection.infrastructure;

import com.cymbalvault.collection.api.CymbalShowcase;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcCymbalShowcase implements CymbalShowcase {

  private final JdbcClient jdbc;

  JdbcCymbalShowcase(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public List<Exhibit> inCollection() {
    return jdbc.sql(
            """
            select c.id, f.name as manufacturer, m.product_line, m.name as model, m.type,
              m.diameter_inches, m.alloy,
              case when c.weight_source = 'MEASURED' then c.weight_grams end as weight_grams,
              c.production_year, c.finish,
              (select a.grade from collection.condition_assessment a where a.cymbal_id = c.id
               order by a.assessed_on desc, a.recorded_at desc limit 1) as grade,
              row_number() over (order by c.registered_at desc, c.id) as recency
            from collection.cymbal_asset c
            join collection.cymbal_model m on m.id = c.model_id
            join collection.manufacturer f on f.id = m.manufacturer_id
            where c.archived_at is null
            order by f.name, m.product_line, m.name, m.diameter_inches, c.id
            """)
        .query(Exhibit.class)
        .list();
  }

  @Override
  public List<Defect> defectsOf(UUID cymbalId) {
    return jdbc.sql(
            """
            select d.type, d.description
            from collection.condition_defect d
            where d.assessment_id = (
                select a.id from collection.condition_assessment a where a.cymbal_id = :cymbal
                order by a.assessed_on desc, a.recorded_at desc limit 1)
            order by d.position
            """)
        .param("cymbal", cymbalId)
        .query(Defect.class)
        .list();
  }
}
