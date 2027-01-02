package com.cymbalvault.marketwatch.infrastructure;

import static com.cymbalvault.marketwatch.infrastructure.Sql.instant;
import static com.cymbalvault.marketwatch.infrastructure.Sql.utc;
import static com.cymbalvault.marketwatch.infrastructure.Sql.uuid;

import com.cymbalvault.marketwatch.application.ScoutQueries;
import com.cymbalvault.marketwatch.application.ScoutViews.Amount;
import com.cymbalvault.marketwatch.application.ScoutViews.DecisionView;
import com.cymbalvault.marketwatch.application.ScoutViews.ExecutionView;
import com.cymbalvault.marketwatch.application.ScoutViews.SightingView;
import com.cymbalvault.marketwatch.application.ScoutViews.SnapshotView;
import com.cymbalvault.marketwatch.domain.Availability;
import com.cymbalvault.marketwatch.domain.DecisionAction;
import com.cymbalvault.marketwatch.domain.ExecutionStatus;
import com.cymbalvault.marketwatch.domain.ExecutionTrigger;
import com.cymbalvault.marketwatch.domain.ReviewState;
import com.cymbalvault.marketwatch.domain.VerdictReason;
import com.cymbalvault.shared.application.PageResult;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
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
class JdbcScoutQueries implements ScoutQueries {

  private static final TypeReference<List<String>> NOTES = new TypeReference<>() {};

  private static final String REVIEW =
      """
      r.state as review_state, r.note as review_note, r.version as review_version, r.good_deal,
        r.verdict_reasons, r.verdict_item, r.verdict_most, r.verdict_currency, r.judged_at
      """;

  /**
   * The words of the search that found an offer first, the owner's correction of its quote, and the
   * offer that the owner sent.
   */
  private static final String QUOTE =
      """
      , fd.brand as search_brand, fd.model as search_model, fd.size as search_size,
        fd.keywords as search_keywords, fd.id as search_id,
        qc.diameter_inches as qc_diameter_inches, qc.weight_grams as qc_weight_grams,
        qc.box_length_cm as qc_box_length_cm, qc.box_width_cm as qc_box_width_cm,
        qc.box_height_cm as qc_box_height_cm, qc.made_in as qc_made_in,
        qc.changed_at as qc_changed_at, scr.reason as sc_reason, scr.word as sc_word,
      """
          + JdbcScreeningRepository.SET_ASIDE
          + " as set_aside, "
          + OfferRows.PROPOSAL;

  private static final String QUOTE_JOINS =
      """
       left join marketwatch.execution fe on fe.id = o.first_execution_id
       left join marketwatch.search_definition fd on fd.id = fe.definition_id
       left join marketwatch.quote_correction qc on qc.offer_id = o.id
       left join marketwatch.proposal pr on pr.offer_id = o.id
       left join marketwatch.screening scr on scr.offer_id = o.id
      """;

  private static final String EXECUTION =
      """
      select e.*, d.name as definition_name from marketwatch.execution e
      left join marketwatch.search_definition d on d.id = e.definition_id
      """;

  private final JdbcClient jdbc;
  private final JsonMapper json;

  JdbcScoutQueries(JdbcClient jdbc, JsonMapper json) {
    this.jdbc = jdbc;
    this.json = json;
  }

  @Override
  public PageResult<OfferRow> offers(OfferFilter filter, int page, int size) {
    StringBuilder where = new StringBuilder(" where true");
    Map<String, Object> params = new HashMap<>();
    if (filter.state() != null) {
      where.append(" and r.state = :state");
      params.put("state", filter.state().name());
    }
    if (filter.setAside() != null) {
      where.append(filter.setAside() ? " and " : " and not ");
      where.append(JdbcScreeningRepository.SET_ASIDE);
    }
    if (filter.onlyCymbals()) {
      where.append(" and ").append(JdbcScreeningRepository.CYMBAL);
    }
    if (filter.good() != null) {
      where.append(" and r.good_deal = :good");
      params.put("good", filter.good());
    }
    if (filter.proposed()) {
      where.append(" and exists (select 1 from marketwatch.proposal p where p.offer_id = o.id)");
    }
    if (filter.unavailable()) {
      where.append(" and o.availability <> 'AVAILABLE'");
    }
    if (!filter.staleBefore().isEmpty()) {
      List<String> parts = new ArrayList<>();
      int i = 0;
      for (Map.Entry<String, Instant> entry : filter.staleBefore().entrySet()) {
        parts.add("(o.provider = :sp" + i + " and o.last_checked_at < :sb" + i + ")");
        params.put("sp" + i, entry.getKey());
        params.put("sb" + i, utc(entry.getValue()));
        i++;
      }
      where.append(" and (").append(String.join(" or ", parts)).append(")");
    }
    if (filter.provider() != null) {
      where.append(" and o.provider = :provider");
      params.put("provider", filter.provider());
    }
    if (filter.definitionId() != null) {
      where.append(
          """
           and exists (select 1 from marketwatch.sighting s
             join marketwatch.subscription sub on sub.id = s.subscription_id
             where s.offer_id = o.id and sub.definition_id = :definition)
          """);
      params.put("definition", filter.definitionId());
    }
    if (filter.text() != null) {
      where.append(" and o.title ilike :text escape '\\'");
      params.put(
          "text",
          "%" + filter.text().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%");
    }
    String from = " from marketwatch.offer o join marketwatch.review r on r.offer_id = o.id";
    long total =
        jdbc.sql("select count(*)" + from + where).params(params).query(Long.class).single();
    params.put("limit", size);
    params.put("offset", page * size);
    List<OfferRow> rows =
        jdbc.sql(
                "select o.*, "
                    + REVIEW
                    + QUOTE
                    + from
                    + QUOTE_JOINS
                    + where
                    + " order by o.last_seen_at desc, o.id limit :limit offset :offset")
            .params(params)
            .query((rs, _) -> row(rs))
            .list();
    return new PageResult<>(rows, total, page, size);
  }

  @Override
  public Optional<OfferRow> offer(UUID id) {
    return jdbc.sql(
            """
            select o.*, %s %s
            from marketwatch.offer o join marketwatch.review r on r.offer_id = o.id %s
            where o.id = :id
            """
                .formatted(REVIEW, QUOTE, QUOTE_JOINS))
        .param("id", id)
        .query((rs, _) -> row(rs))
        .optional();
  }

  @Override
  public List<SnapshotView> snapshots(UUID offerId) {
    return jdbc.sql(
            """
            select * from marketwatch.snapshot where offer_id = :id
            order by observed_at desc limit 100
            """)
        .param("id", offerId)
        .query((rs, _) ->
            new SnapshotView(
                instant(rs, "observed_at"),
                amount(rs.getBigDecimal("price"), rs.getString("currency")),
                amount(rs.getBigDecimal("shipping_cost"), rs.getString("shipping_currency")),
                Availability.valueOf(rs.getString("availability"))))
        .list();
  }

  @Override
  public List<SightingView> sightings(UUID offerId) {
    return jdbc.sql(
            """
            select s.*, sub.definition_id, sub.provider, sub.marketplace, d.name
            from marketwatch.sighting s
            join marketwatch.subscription sub on sub.id = s.subscription_id
            join marketwatch.search_definition d on d.id = sub.definition_id
            where s.offer_id = :id
            order by s.first_seen_at
            """)
        .param("id", offerId)
        .query((rs, _) ->
            new SightingView(
                uuid(rs, "subscription_id"),
                uuid(rs, "definition_id"),
                rs.getString("name"),
                rs.getString("provider"),
                rs.getString("marketplace"),
                instant(rs, "first_seen_at"),
                instant(rs, "last_seen_at")))
        .list();
  }

  @Override
  public List<DecisionView> decisions(UUID offerId) {
    return jdbc.sql(
            "select * from marketwatch.decision where offer_id = :id order by decided_at desc, id")
        .param("id", offerId)
        .query((rs, _) ->
            new DecisionView(
                DecisionAction.valueOf(rs.getString("action")),
                rs.getString("reason"),
                instant(rs, "decided_at")))
        .list();
  }

  @Override
  public PageResult<ExecutionView> executions(
      UUID subscriptionId, UUID definitionId, int page, int size) {
    String where =
        """
         where (cast(:subscription as uuid) is null or e.subscription_id = :subscription)
           and (cast(:definition as uuid) is null or e.definition_id = :definition)
        """;
    Map<String, Object> params = new HashMap<>();
    params.put("subscription", subscriptionId);
    params.put("definition", definitionId);
    long total =
        jdbc.sql("select count(*) from marketwatch.execution e" + where)
            .params(params)
            .query(Long.class)
            .single();
    params.put("limit", size);
    params.put("offset", page * size);
    List<ExecutionView> items =
        jdbc.sql(EXECUTION + where + " order by e.queued_at desc, e.id limit :limit offset :offset")
            .params(params)
            .query((rs, _) -> execution(rs))
            .list();
    return new PageResult<>(items, total, page, size);
  }

  @Override
  public Optional<ExecutionView> execution(UUID id) {
    return jdbc.sql(EXECUTION + " where e.id = :id")
        .param("id", id)
        .query((rs, _) -> execution(rs))
        .optional();
  }

  @Override
  public Map<ReviewState, Integer> offerCounts() {
    Map<ReviewState, Integer> counts = new EnumMap<>(ReviewState.class);
    for (ReviewState state : ReviewState.values()) {
      counts.put(state, 0);
    }
    jdbc.sql(
            "select r.state, count(*) as n from marketwatch.review r where not "
                + JdbcScreeningRepository.SET_ASIDE
                + " group by r.state")
        .query((rs, _) -> {
          counts.put(ReviewState.valueOf(rs.getString("state")), rs.getInt("n"));
          return null;
        })
        .list();
    return counts;
  }

  @Override
  public Map<Boolean, Integer> verdictCounts() {
    Map<Boolean, Integer> counts = new HashMap<>();
    jdbc.sql(
            """
            select good_deal, count(*) as n from marketwatch.review
            where good_deal is not null group by good_deal
            """)
        .query((rs, _) -> counts.put(rs.getBoolean("good_deal"), rs.getInt("n")))
        .list();
    return counts;
  }

  @Override
  public Map<VerdictReason, Integer> reasonCounts() {
    Map<VerdictReason, Integer> counts = new EnumMap<>(VerdictReason.class);
    jdbc.sql(
            """
            select reason, count(*) as n
            from marketwatch.review, unnest(string_to_array(verdict_reasons, ',')) as reason
            where good_deal is not null group by reason
            """)
        .query((rs, _) -> counts.put(VerdictReason.valueOf(rs.getString("reason")), rs.getInt("n")))
        .list();
    return counts;
  }

  @Override
  public Map<UUID, Integer> newOffersByDefinition() {
    Map<UUID, Integer> counts = new HashMap<>();
    jdbc.sql(
            """
            select sub.definition_id, count(distinct s.offer_id) as n
            from marketwatch.sighting s
            join marketwatch.subscription sub on sub.id = s.subscription_id
            join marketwatch.review r on r.offer_id = s.offer_id
            where r.state = 'NEW' and not %s
            group by sub.definition_id
            """
                .formatted(JdbcScreeningRepository.SET_ASIDE))
        .query((rs, _) -> {
          counts.put(uuid(rs, "definition_id"), rs.getInt("n"));
          return null;
        })
        .list();
    return counts;
  }

  @Override
  public Optional<ExecutionView> lastExecution(String provider) {
    return jdbc.sql(EXECUTION + " where e.provider = :provider order by e.queued_at desc limit 1")
        .param("provider", provider)
        .query((rs, _) -> execution(rs))
        .optional();
  }

  private static OfferRow row(ResultSet rs) throws SQLException {
    return new OfferRow(
        OfferRows.offer(rs),
        ReviewState.valueOf(rs.getString("review_state")),
        rs.getString("review_note"),
        OfferRows.verdict(rs),
        rs.getLong("review_version"),
        rs.getObject("search_id") == null
            ? null
            : new SearchWords(
                rs.getString("search_brand"),
                rs.getString("search_model"),
                rs.getString("search_size"),
                rs.getString("search_keywords")),
        OfferRows.correction(rs),
        OfferRows.proposal(rs),
        OfferRows.screening(rs));
  }

  private ExecutionView execution(ResultSet rs) throws SQLException {
    return new ExecutionView(
        uuid(rs, "id"),
        uuid(rs, "subscription_id"),
        uuid(rs, "definition_id"),
        rs.getString("definition_name"),
        rs.getString("provider"),
        rs.getString("marketplace"),
        ExecutionTrigger.valueOf(rs.getString("trigger")),
        ExecutionStatus.valueOf(rs.getString("status")),
        instant(rs, "queued_at"),
        instant(rs, "started_at"),
        instant(rs, "finished_at"),
        rs.getInt("attempts"),
        rs.getInt("pages"),
        rs.getInt("found"),
        rs.getInt("new_offers"),
        rs.getInt("updated_offers"),
        rs.getInt("duplicates"),
        rs.getInt("rejected"),
        rs.getInt("calls"),
        Sql.integer(rs, "quota_remaining"),
        rs.getString("error_code"),
        rs.getString("error_detail"),
        json.readValue(rs.getString("criteria_notes"), NOTES));
  }

  private static Amount amount(BigDecimal value, String currency) {
    return value == null || currency == null ? null : new Amount(value, currency);
  }
}
