package com.cymbalvault.collection.infrastructure;

import com.cymbalvault.collection.api.CymbalDescriptions;
import com.cymbalvault.collection.domain.ConditionGrade;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcCymbalDescriptions implements CymbalDescriptions {

  private record Assessment(UUID id, String grade, LocalDate assessedOn) {}

  private final JdbcClient jdbc;

  JdbcCymbalDescriptions(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public Optional<Description> describe(UUID cymbalId) {
    return jdbc.sql(
            """
            select f.name as manufacturer, m.product_line, m.name as model, m.type,
              m.diameter_inches, m.alloy, c.production_year, c.finish, c.markings,
              case when c.weight_source = 'MEASURED' then c.weight_grams end as weight_grams
            from collection.cymbal_asset c
            join collection.cymbal_model m on m.id = c.model_id
            join collection.manufacturer f on f.id = m.manufacturer_id
            where c.id = :id
            """)
        .param("id", cymbalId)
        .query((rs, _) ->
            new Description(
                rs.getString("manufacturer"),
                rs.getString("product_line"),
                rs.getString("model"),
                rs.getString("type"),
                rs.getBigDecimal("diameter_inches"),
                rs.getString("alloy"),
                rs.getObject("weight_grams", Integer.class),
                rs.getObject("production_year", Integer.class),
                rs.getString("finish"),
                rs.getString("markings")))
        .optional();
  }

  @Override
  public Optional<Condition> condition(UUID cymbalId) {
    return jdbc.sql(
            """
            select id, grade, assessed_on from collection.condition_assessment
            where cymbal_id = :id order by assessed_on desc, recorded_at desc limit 1
            """)
        .param("id", cymbalId)
        .query((rs, _) ->
            new Assessment(
                rs.getObject("id", UUID.class),
                rs.getString("grade"),
                rs.getObject("assessed_on", LocalDate.class)))
        .optional()
        .map(latest -> new Condition(latest.grade(), latest.assessedOn(), damage(latest.id())));
  }

  @Override
  public List<String> grades() {
    return Arrays.stream(ConditionGrade.values()).map(Enum::name).toList();
  }

  private List<Damage> damage(UUID assessmentId) {
    return jdbc.sql(
            """
            select type, description from collection.condition_defect
            where assessment_id = :id order by position
            """)
        .param("id", assessmentId)
        .query((rs, _) -> new Damage(rs.getString("type"), rs.getString("description")))
        .list();
  }
}
