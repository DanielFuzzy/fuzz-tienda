package com.cymbalvault.marketwatch.infrastructure;

import static com.cymbalvault.marketwatch.infrastructure.Sql.choice;
import static com.cymbalvault.marketwatch.infrastructure.Sql.instant;
import static com.cymbalvault.marketwatch.infrastructure.Sql.name;
import static com.cymbalvault.marketwatch.infrastructure.Sql.utc;
import static com.cymbalvault.marketwatch.infrastructure.Sql.uuid;

import com.cymbalvault.marketwatch.domain.BuyingFormat;
import com.cymbalvault.marketwatch.domain.EquipmentCategory;
import com.cymbalvault.marketwatch.domain.ItemCondition;
import com.cymbalvault.marketwatch.domain.LeftOut;
import com.cymbalvault.marketwatch.domain.Priority;
import com.cymbalvault.marketwatch.domain.Schedule;
import com.cymbalvault.marketwatch.domain.SearchCriteria;
import com.cymbalvault.marketwatch.domain.SearchDefinition;
import com.cymbalvault.marketwatch.domain.SearchRepository;
import com.cymbalvault.marketwatch.domain.SearchSubscription;
import com.cymbalvault.marketwatch.domain.SubscriptionState;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Time;
import java.time.Instant;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

@Repository
class JdbcSearchRepository implements SearchRepository {

  private static final TypeReference<LinkedHashMap<String, String>> SETTINGS =
      new TypeReference<>() {};

  private final JdbcClient jdbc;
  private final JsonMapper json;

  JdbcSearchRepository(JdbcClient jdbc, JsonMapper json) {
    this.jdbc = jdbc;
    this.json = json;
  }

  @Override
  public List<SearchDefinition> definitions(boolean withArchived) {
    return jdbc.sql(
            """
            select * from marketwatch.search_definition
            where :all or archived_at is null
            order by archived_at nulls first, created_at desc, id
            """)
        .param("all", withArchived)
        .query((rs, _) -> definition(rs))
        .list();
  }

  @Override
  public Optional<SearchDefinition> definition(UUID id) {
    return jdbc.sql("select * from marketwatch.search_definition where id = :id")
        .param("id", id)
        .query((rs, _) -> definition(rs))
        .optional();
  }

  @Override
  public void add(SearchDefinition d) {
    jdbc.sql(
            """
            insert into marketwatch.search_definition (id, name, notes, priority, category, keywords,
              brand, model, size, min_condition, min_price, max_price, currency, item_country,
              ships_to_country, ships_to_postal_code, buying_formats, left_out, archived_at,
              created_at, updated_at, version)
            values (:id, :name, :notes, :priority, :category, :keywords, :brand, :model, :size,
              :minCondition, :minPrice, :maxPrice, :currency, :itemCountry, :shipsTo, :postalCode,
              :formats, :leftOut, :archived, :created, :updated, 0)
            """)
        .params(values(d))
        .update();
  }

  @Override
  public void update(SearchDefinition d) {
    int changed =
        jdbc.sql(
                """
                update marketwatch.search_definition set name = :name, notes = :notes,
                  priority = :priority, category = :category, keywords = :keywords, brand = :brand,
                  model = :model, size = :size, min_condition = :minCondition,
                  min_price = :minPrice, max_price = :maxPrice, currency = :currency,
                  item_country = :itemCountry, ships_to_country = :shipsTo,
                  ships_to_postal_code = :postalCode, buying_formats = :formats,
                  left_out = :leftOut,
                  archived_at = :archived, updated_at = :updated, version = version + 1
                where id = :id and version = :version
                """)
            .params(values(d))
            .update();
    if (changed == 0) {
      throw new OptimisticLockingFailureException("The search was changed in the meantime");
    }
  }

  @Override
  public List<SearchSubscription> subscriptionsOf(UUID definitionId) {
    return jdbc.sql(
            """
            select * from marketwatch.subscription where definition_id = :id
            order by created_at, id
            """)
        .param("id", definitionId)
        .query((rs, _) -> subscription(rs))
        .list();
  }

  @Override
  public List<SearchSubscription> subscriptions() {
    return jdbc.sql("select * from marketwatch.subscription order by created_at, id")
        .query((rs, _) -> subscription(rs))
        .list();
  }

  @Override
  public Optional<SearchSubscription> subscription(UUID id) {
    return jdbc.sql("select * from marketwatch.subscription where id = :id")
        .param("id", id)
        .query((rs, _) -> subscription(rs))
        .optional();
  }

  @Override
  public Optional<SearchSubscription> lockSubscription(UUID id) {
    return jdbc.sql("select * from marketwatch.subscription where id = :id for update")
        .param("id", id)
        .query((rs, _) -> subscription(rs))
        .optional();
  }

  @Override
  public void add(SearchSubscription s) {
    jdbc.sql(
            """
            insert into marketwatch.subscription (id, definition_id, provider, marketplace, settings,
              schedule_kind, schedule_hours, schedule_at, time_zone, state, next_run_at, last_run_at,
              last_success_at, last_outcome, consecutive_failures, created_at, updated_at, version)
            values (:id, :definition, :provider, :marketplace, cast(:settings as jsonb), :kind,
              :hours, :at, :zone, :state, :next, :lastRun, :lastSuccess, :outcome, :failures,
              :created, :updated, 0)
            """)
        .params(values(s))
        .update();
  }

  @Override
  public void update(SearchSubscription s) {
    int changed =
        jdbc.sql(
                """
                update marketwatch.subscription set marketplace = :marketplace,
                  settings = cast(:settings as jsonb), schedule_kind = :kind,
                  schedule_hours = :hours, schedule_at = :at, time_zone = :zone, state = :state,
                  next_run_at = :next, last_run_at = :lastRun, last_success_at = :lastSuccess,
                  last_outcome = :outcome, consecutive_failures = :failures,
                  updated_at = :updated, version = version + 1
                where id = :id and version = :version
                """)
            .params(values(s))
            .update();
    if (changed == 0) {
      throw new OptimisticLockingFailureException("The source was changed in the meantime");
    }
  }

  @Override
  public List<SearchSubscription> lockDue(Instant now, int limit) {
    return jdbc.sql(
            """
            select * from marketwatch.subscription
            where state = 'ACTIVE' and next_run_at <= :now
            order by next_run_at, id
            limit :limit
            for update skip locked
            """)
        .param("now", utc(now))
        .param("limit", limit)
        .query((rs, _) -> subscription(rs))
        .list();
  }

  private static Map<String, Object> values(SearchDefinition d) {
    SearchCriteria c = d.criteria();
    Map<String, Object> values = new HashMap<>();
    values.put("id", d.id());
    values.put("name", d.name());
    values.put("notes", d.notes());
    values.put("priority", d.priority().name());
    values.put("category", c.category().name());
    values.put("keywords", c.keywords());
    values.put("brand", c.brand());
    values.put("model", c.model());
    values.put("size", c.size());
    values.put("minCondition", name(c.minCondition()));
    values.put("minPrice", c.minPrice());
    values.put("maxPrice", c.maxPrice());
    values.put("currency", c.currency());
    values.put("itemCountry", c.itemCountry());
    values.put("shipsTo", c.shipsToCountry());
    values.put("postalCode", c.shipsToPostalCode());
    values.put("formats", BuyingFormat.write(c.buyingFormats()));
    values.put("leftOut", c.leftOut().write());
    values.put("archived", utc(d.archivedAt()));
    values.put("created", utc(d.createdAt()));
    values.put("updated", utc(d.updatedAt()));
    values.put("version", d.version());
    return values;
  }

  private Map<String, Object> values(SearchSubscription s) {
    Map<String, Object> values = new HashMap<>();
    values.put("id", s.id());
    values.put("definition", s.definitionId());
    values.put("provider", s.provider());
    values.put("marketplace", s.marketplace());
    values.put("settings", json.writeValueAsString(new LinkedHashMap<>(s.settings())));
    values.put("kind", s.schedule().kind().name());
    values.put("hours", s.schedule().hours());
    values.put("at", s.schedule().at() == null ? null : Time.valueOf(s.schedule().at()));
    values.put("zone", s.schedule().zone().getId());
    values.put("state", s.state().name());
    values.put("next", utc(s.nextRunAt()));
    values.put("lastRun", utc(s.lastRunAt()));
    values.put("lastSuccess", utc(s.lastSuccessAt()));
    values.put("outcome", s.lastOutcome());
    values.put("failures", s.consecutiveFailures());
    values.put("created", utc(s.createdAt()));
    values.put("updated", utc(s.updatedAt()));
    values.put("version", s.version());
    return values;
  }

  private static SearchDefinition definition(ResultSet rs) throws SQLException {
    SearchCriteria criteria =
        new SearchCriteria(
            EquipmentCategory.valueOf(rs.getString("category")),
            rs.getString("keywords"),
            rs.getString("brand"),
            rs.getString("model"),
            rs.getString("size"),
            choice(ItemCondition.class, rs.getString("min_condition")),
            rs.getBigDecimal("min_price"),
            rs.getBigDecimal("max_price"),
            rs.getString("currency"),
            rs.getString("item_country"),
            rs.getString("ships_to_country"),
            rs.getString("ships_to_postal_code"),
            BuyingFormat.read(rs.getString("buying_formats")),
            LeftOut.read(rs.getString("left_out")));
    return new SearchDefinition(
        uuid(rs, "id"),
        rs.getString("name"),
        rs.getString("notes"),
        Priority.valueOf(rs.getString("priority")),
        criteria,
        instant(rs, "archived_at"),
        instant(rs, "created_at"),
        instant(rs, "updated_at"),
        rs.getLong("version"));
  }

  private SearchSubscription subscription(ResultSet rs) throws SQLException {
    Time at = rs.getTime("schedule_at");
    Schedule schedule =
        new Schedule(
            Schedule.Kind.valueOf(rs.getString("schedule_kind")),
            Sql.integer(rs, "schedule_hours"),
            at == null ? null : at.toLocalTime(),
            ZoneId.of(rs.getString("time_zone")));
    return new SearchSubscription(
        uuid(rs, "id"),
        uuid(rs, "definition_id"),
        rs.getString("provider"),
        rs.getString("marketplace"),
        json.readValue(rs.getString("settings"), SETTINGS),
        schedule,
        SubscriptionState.valueOf(rs.getString("state")),
        instant(rs, "next_run_at"),
        instant(rs, "last_run_at"),
        instant(rs, "last_success_at"),
        rs.getString("last_outcome"),
        rs.getInt("consecutive_failures"),
        instant(rs, "created_at"),
        instant(rs, "updated_at"),
        rs.getLong("version"));
  }
}
