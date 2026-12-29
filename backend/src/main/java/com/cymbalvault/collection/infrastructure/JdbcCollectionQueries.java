package com.cymbalvault.collection.infrastructure;

import com.cymbalvault.collection.application.CollectionQueries;
import com.cymbalvault.collection.domain.ArchiveReason;
import com.cymbalvault.collection.domain.ConditionGrade;
import com.cymbalvault.collection.domain.CymbalStatus;
import com.cymbalvault.collection.domain.CymbalTraits;
import com.cymbalvault.collection.domain.CymbalType;
import com.cymbalvault.collection.domain.DefectType;
import com.cymbalvault.collection.domain.WeighedCymbal;
import com.cymbalvault.collection.domain.WeightSource;
import com.cymbalvault.shared.application.PageResult;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** Plain SQL projections over the collection schema. */
@Repository
@Transactional(readOnly = true)
class JdbcCollectionQueries implements CollectionQueries {

  private static final String MODEL_COLUMNS =
      """
      m.id as model_id, m.manufacturer_id, f.name as manufacturer_name, m.product_line,
      m.name as model_name, m.type, m.diameter_inches, m.alloy,
      (select count(*) from collection.cymbal_asset x
        where x.model_id = m.id and x.archived_at is null) as cymbal_count
      """;

  private static final String CYMBAL_TABLES =
      """
      from collection.cymbal_asset c
      join collection.cymbal_model m on m.id = c.model_id
      join collection.manufacturer f on f.id = m.manufacturer_id
      left join lateral (
        select a.grade from collection.condition_assessment a where a.cymbal_id = c.id
        order by a.assessed_on desc, a.recorded_at desc limit 1) latest on true
      """;

  private final JdbcClient jdbc;

  JdbcCollectionQueries(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public List<ManufacturerView> manufacturers() {
    return jdbc.sql(
            """
            select f.id, f.name, f.country, count(m.id) as model_count
            from collection.manufacturer f
            left join collection.cymbal_model m on m.manufacturer_id = f.id
            group by f.id order by lower(f.name)
            """)
        .query((rs, _) ->
            new ManufacturerView(
                uuid(rs, "id"),
                rs.getString("name"),
                rs.getString("country"),
                rs.getInt("model_count")))
        .list();
  }

  @Override
  public List<ModelView> models() {
    return jdbc.sql(
            "select "
                + MODEL_COLUMNS
                + """
                from collection.cymbal_model m
                join collection.manufacturer f on f.id = m.manufacturer_id
                order by lower(f.name), lower(m.product_line), lower(m.name), m.diameter_inches
                """)
        .query((rs, _) -> model(rs))
        .list();
  }

  @Override
  public PageResult<CymbalSummary> search(CymbalSearch search) {
    List<String> conditions = new ArrayList<>(List.of("true"));
    Map<String, Object> params = new HashMap<>();

    if (search.text() != null && !search.text().isBlank()) {
      // Every word must match somewhere, so "paiste 18 crash" narrows as expected.
      String[] words = search.text().strip().split("\\s+");
      for (int i = 0; i < words.length; i++) {
        conditions.add(
            """
            concat_ws(' ', f.name, m.product_line, m.name, replace(m.type, '_', ' '),
              trim_scale(m.diameter_inches), c.nickname, c.serial_number, c.finish, c.markings)
              ilike :word%d
            """
                .formatted(i));
        params.put("word" + i, "%" + escapeLike(words[i]) + "%");
      }
    }
    if (search.manufacturerId() != null) {
      conditions.add("m.manufacturer_id = :manufacturerId");
      params.put("manufacturerId", search.manufacturerId());
    }
    if (search.type() != null) {
      conditions.add("m.type = :type");
      params.put("type", search.type().name());
    }
    if (search.grade() != null) {
      conditions.add("latest.grade = :grade");
      params.put("grade", search.grade().name());
    }
    if (search.minDiameter() != null) {
      conditions.add("m.diameter_inches >= :minDiameter");
      params.put("minDiameter", search.minDiameter());
    }
    if (search.maxDiameter() != null) {
      conditions.add("m.diameter_inches <= :maxDiameter");
      params.put("maxDiameter", search.maxDiameter());
    }
    if (search.status() != null) {
      conditions.add(
          search.status() == CymbalStatus.ARCHIVED
              ? "c.archived_at is not null"
              : "c.archived_at is null");
    }
    String where = " where " + String.join(" and ", conditions);
    String orderBy =
        switch (search.sort()) {
          case NEWEST -> "c.registered_at desc, c.id";
          case NAME -> "lower(f.name), lower(m.product_line), lower(m.name), c.id";
          case DIAMETER -> "m.diameter_inches desc, lower(f.name), c.id";
        };

    long total =
        jdbc.sql("select count(*) " + CYMBAL_TABLES + where)
            .params(params)
            .query(Long.class)
            .single();
    List<CymbalSummary> items =
        jdbc.sql(
                """
                select c.id, f.name as manufacturer_name, m.product_line, m.name as model_name,
                  m.type, m.diameter_inches, c.nickname, c.serial_number, latest.grade,
                  c.archived_at, c.registered_at
                """
                    + CYMBAL_TABLES
                    + where
                    + " order by "
                    + orderBy
                    + " limit :limit offset :offset")
            .params(params)
            .param("limit", search.size())
            .param("offset", (long) search.page() * search.size())
            .query((rs, _) -> summary(rs))
            .list();
    return new PageResult<>(items, total, search.page(), search.size());
  }

  @Override
  public Optional<CymbalView> cymbal(UUID id) {
    return jdbc.sql("select c.*, " + MODEL_COLUMNS + CYMBAL_TABLES + " where c.id = :id")
        .param("id", id)
        .query((rs, _) ->
            new CymbalView(
                uuid(rs, "id"),
                model(rs),
                rs.getString("nickname"),
                rs.getString("serial_number"),
                rs.getObject("weight_grams", Integer.class),
                enumValue(WeightSource.class, rs.getString("weight_source")),
                rs.getObject("production_year", Integer.class),
                rs.getString("finish"),
                rs.getString("markings"),
                rs.getString("notes"),
                instant(rs, "registered_at"),
                status(rs),
                enumValue(ArchiveReason.class, rs.getString("archive_reason")),
                instant(rs, "archived_at"),
                rs.getLong("version")))
        .optional();
  }

  @Override
  public List<WeighedCymbal> weighed(CymbalType type) {
    return jdbc.sql(
            """
            select c.id, c.weight_grams, c.nickname, f.name as manufacturer, m.product_line,
              m.name as model_name, m.type, m.diameter_inches, m.alloy
            from collection.cymbal_asset c
            join collection.cymbal_model m on m.id = c.model_id
            join collection.manufacturer f on f.id = m.manufacturer_id
            where c.weight_source = 'MEASURED' and m.type = :type
            """)
        .param("type", type.name())
        .query((rs, _) ->
            new WeighedCymbal(
                uuid(rs, "id"),
                String.join(
                        " ",
                        rs.getString("manufacturer"),
                        rs.getString("product_line"),
                        rs.getString("model_name"))
                    + (rs.getString("nickname") == null
                        ? ""
                        : " (" + rs.getString("nickname") + ")"),
                new CymbalTraits(
                    rs.getString("manufacturer"),
                    rs.getString("product_line"),
                    rs.getString("model_name"),
                    CymbalType.valueOf(rs.getString("type")),
                    rs.getBigDecimal("diameter_inches"),
                    rs.getString("alloy")),
                rs.getInt("weight_grams")))
        .list();
  }

  @Override
  public List<AssessmentView> conditionHistory(UUID cymbalId) {
    Map<UUID, List<DefectView>> defects = new HashMap<>();
    jdbc.sql(
            """
            select d.assessment_id, d.type, d.description
            from collection.condition_defect d
            join collection.condition_assessment a on a.id = d.assessment_id
            where a.cymbal_id = :cymbalId order by d.assessment_id, d.position
            """)
        .param("cymbalId", cymbalId)
        .query(rs -> {
          defects
              .computeIfAbsent(uuid(rs, "assessment_id"), _ -> new ArrayList<>())
              .add(
                  new DefectView(
                      DefectType.valueOf(rs.getString("type")), rs.getString("description")));
        });
    return jdbc.sql(
            """
            select id, assessed_on, grade, notes, recorded_at
            from collection.condition_assessment
            where cymbal_id = :cymbalId order by assessed_on desc, recorded_at desc
            """)
        .param("cymbalId", cymbalId)
        .query((rs, _) ->
            new AssessmentView(
                uuid(rs, "id"),
                rs.getObject("assessed_on", LocalDate.class),
                ConditionGrade.valueOf(rs.getString("grade")),
                defects.getOrDefault(uuid(rs, "id"), List.of()),
                rs.getString("notes"),
                instant(rs, "recorded_at")))
        .list();
  }

  @Override
  public CollectionSummary summary() {
    List<Count> byManufacturer = countActiveBy("f.name");
    int withoutAssessment =
        jdbc.sql(
                "select count(*) "
                    + CYMBAL_TABLES
                    + " where c.archived_at is null and latest.grade is null")
            .query(Integer.class)
            .single();
    return new CollectionSummary(
        byManufacturer.stream().mapToInt(Count::count).sum(),
        byManufacturer.size(),
        withoutAssessment,
        byManufacturer,
        countActiveBy("m.type"));
  }

  /** The column is always a constant from this class, never user input. */
  private List<Count> countActiveBy(String column) {
    return jdbc.sql(
            "select %1$s as label, count(*) as total %2$s where c.archived_at is null group by %1$s order by total desc, label"
                .formatted(column, CYMBAL_TABLES))
        .query((rs, _) -> new Count(rs.getString("label"), rs.getInt("total")))
        .list();
  }

  private static CymbalSummary summary(ResultSet rs) throws SQLException {
    return new CymbalSummary(
        uuid(rs, "id"),
        rs.getString("manufacturer_name"),
        rs.getString("product_line"),
        rs.getString("model_name"),
        CymbalType.valueOf(rs.getString("type")),
        rs.getBigDecimal("diameter_inches"),
        rs.getString("nickname"),
        rs.getString("serial_number"),
        enumValue(ConditionGrade.class, rs.getString("grade")),
        status(rs),
        instant(rs, "registered_at"));
  }

  private static ModelView model(ResultSet rs) throws SQLException {
    return new ModelView(
        uuid(rs, "model_id"),
        uuid(rs, "manufacturer_id"),
        rs.getString("manufacturer_name"),
        rs.getString("product_line"),
        rs.getString("model_name"),
        CymbalType.valueOf(rs.getString("type")),
        rs.getBigDecimal("diameter_inches"),
        rs.getString("alloy"),
        rs.getInt("cymbal_count"));
  }

  private static CymbalStatus status(ResultSet rs) throws SQLException {
    return rs.getObject("archived_at") == null ? CymbalStatus.IN_COLLECTION : CymbalStatus.ARCHIVED;
  }

  private static UUID uuid(ResultSet rs, String column) throws SQLException {
    return rs.getObject(column, UUID.class);
  }

  private static Instant instant(ResultSet rs, String column) throws SQLException {
    OffsetDateTime value = rs.getObject(column, OffsetDateTime.class);
    return value == null ? null : value.toInstant();
  }

  private static <E extends Enum<E>> E enumValue(Class<E> type, String value) {
    return value == null ? null : Enum.valueOf(type, value);
  }

  private static String escapeLike(String word) {
    return word.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
  }
}
