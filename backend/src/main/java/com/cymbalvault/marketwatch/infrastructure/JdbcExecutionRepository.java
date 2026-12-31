package com.cymbalvault.marketwatch.infrastructure;

import static com.cymbalvault.marketwatch.infrastructure.Sql.instant;
import static com.cymbalvault.marketwatch.infrastructure.Sql.utc;
import static com.cymbalvault.marketwatch.infrastructure.Sql.uuid;

import com.cymbalvault.marketwatch.domain.ExecutionRepository;
import com.cymbalvault.marketwatch.domain.ExecutionStatus;
import com.cymbalvault.marketwatch.domain.ExecutionTrigger;
import com.cymbalvault.marketwatch.domain.SearchExecution;
import com.cymbalvault.marketwatch.domain.SearchExecution.Counts;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

@Repository
class JdbcExecutionRepository implements ExecutionRepository {

  private static final TypeReference<List<String>> NOTES = new TypeReference<>() {};

  private final JdbcClient jdbc;
  private final JsonMapper json;

  JdbcExecutionRepository(JdbcClient jdbc, JsonMapper json) {
    this.jdbc = jdbc;
    this.json = json;
  }

  @Override
  public Optional<SearchExecution> find(UUID id) {
    return jdbc.sql("select * from marketwatch.execution where id = :id")
        .param("id", id)
        .query((rs, _) -> execution(rs))
        .optional();
  }

  @Override
  public Optional<SearchExecution> lock(UUID id) {
    return jdbc.sql("select * from marketwatch.execution where id = :id for update")
        .param("id", id)
        .query((rs, _) -> execution(rs))
        .optional();
  }

  /** The unique index on open runs decides, so two requests at once can't both start one. */
  @Override
  public boolean add(SearchExecution e) {
    return jdbc.sql(
                """
                insert into marketwatch.execution (id, subscription_id, definition_id, provider,
                  marketplace, trigger, status, queued_at, started_at, finished_at, attempts, pages,
                  found, new_offers, updated_offers, duplicates, rejected, calls, quota_remaining,
                  error_code, error_detail, retry_at, criteria_notes)
                values (:id, :subscription, :definition, :provider, :marketplace, :trigger, :status,
                  :queued, :started, :finished, :attempts, :pages, :found, :newOffers, :updated,
                  :duplicates, :rejected, :calls, :quota, :errorCode, :errorDetail, :retryAt,
                  cast(:notes as jsonb))
                on conflict (subscription_id) where status in ('QUEUED', 'RUNNING', 'RETRYING')
                do nothing
                """)
            .params(values(e))
            .update()
        == 1;
  }

  @Override
  public void update(SearchExecution e) {
    jdbc.sql(
            """
            update marketwatch.execution set status = :status, started_at = :started,
              finished_at = :finished, attempts = :attempts, pages = :pages, found = :found,
              new_offers = :newOffers, updated_offers = :updated, duplicates = :duplicates,
              rejected = :rejected, calls = :calls, quota_remaining = :quota,
              error_code = :errorCode, error_detail = :errorDetail, retry_at = :retryAt,
              criteria_notes = cast(:notes as jsonb)
            where id = :id
            """)
        .params(values(e))
        .update();
  }

  @Override
  public Optional<SearchExecution> openOf(UUID subscriptionId) {
    return jdbc.sql(
            """
            select * from marketwatch.execution
            where subscription_id = :id and status in ('QUEUED', 'RUNNING', 'RETRYING')
            """)
        .param("id", subscriptionId)
        .query((rs, _) -> execution(rs))
        .optional();
  }

  private Map<String, Object> values(SearchExecution e) {
    Map<String, Object> values = new HashMap<>();
    values.put("id", e.id());
    values.put("subscription", e.subscriptionId());
    values.put("definition", e.definitionId());
    values.put("provider", e.provider());
    values.put("marketplace", e.marketplace());
    values.put("trigger", e.trigger().name());
    values.put("status", e.status().name());
    values.put("queued", utc(e.queuedAt()));
    values.put("started", utc(e.startedAt()));
    values.put("finished", utc(e.finishedAt()));
    values.put("attempts", e.attempts());
    values.put("pages", e.counts().pages());
    values.put("found", e.counts().found());
    values.put("newOffers", e.counts().newOffers());
    values.put("updated", e.counts().updatedOffers());
    values.put("duplicates", e.counts().duplicates());
    values.put("rejected", e.counts().rejected());
    values.put("calls", e.counts().calls());
    values.put("quota", e.quotaRemaining());
    values.put("errorCode", e.errorCode());
    values.put("errorDetail", e.errorDetail());
    values.put("retryAt", utc(e.retryAt()));
    values.put("notes", json.writeValueAsString(e.criteriaNotes()));
    return values;
  }

  SearchExecution execution(ResultSet rs) throws SQLException {
    return new SearchExecution(
        uuid(rs, "id"),
        uuid(rs, "subscription_id"),
        uuid(rs, "definition_id"),
        rs.getString("provider"),
        rs.getString("marketplace"),
        ExecutionTrigger.valueOf(rs.getString("trigger")),
        ExecutionStatus.valueOf(rs.getString("status")),
        instant(rs, "queued_at"),
        instant(rs, "started_at"),
        instant(rs, "finished_at"),
        rs.getInt("attempts"),
        new Counts(
            rs.getInt("pages"),
            rs.getInt("found"),
            rs.getInt("new_offers"),
            rs.getInt("updated_offers"),
            rs.getInt("duplicates"),
            rs.getInt("rejected"),
            rs.getInt("calls")),
        Sql.integer(rs, "quota_remaining"),
        rs.getString("error_code"),
        rs.getString("error_detail"),
        instant(rs, "retry_at"),
        json.readValue(rs.getString("criteria_notes"), NOTES));
  }
}
