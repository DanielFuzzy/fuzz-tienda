package com.cymbalvault.bargaining.infrastructure;

import com.cymbalvault.bargaining.domain.OfferRules;
import com.cymbalvault.bargaining.domain.OfferState;
import com.cymbalvault.bargaining.domain.PriceOffer;
import com.cymbalvault.bargaining.domain.PriceOffers;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcPriceOffers implements PriceOffers {

  private static final String COLUMNS =
      """
      id, account_id, cymbal_id, cymbal_name, asked, currency, amount, message, state, counter,
      reply, agreed, created_at, answered_at, answered_by, expires_at, version
      """;

  /** Waiting for somebody, or holding an agreed price. */
  private static final String LIVE = "state in ('PENDING', 'COUNTERED', 'ACCEPTED')";

  private final JdbcClient jdbc;

  JdbcPriceOffers(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public void add(PriceOffer offer) {
    jdbc.sql(
            """
            insert into bargaining.offer (id, account_id, cymbal_id, cymbal_name, asked, currency,
                amount, message, state, counter, reply, agreed, created_at, answered_at,
                answered_by, expires_at, version)
            values (:id, :account, :cymbal, :name, :asked, :currency, :amount, :message, :state,
                :counter, :reply, :agreed, :created, :answered, :by, :expires, 0)
            """)
        .param("id", offer.id())
        .param("account", offer.accountId())
        .param("cymbal", offer.cymbalId())
        .param("name", offer.cymbalName())
        .param("asked", offer.asked())
        .param("currency", offer.currency())
        .param("amount", offer.amount())
        .param("message", offer.message())
        .param("state", offer.state().name())
        .param("counter", offer.counter())
        .param("reply", offer.reply())
        .param("agreed", offer.agreed())
        .param("created", at(offer.createdAt()))
        .param("answered", at(offer.answeredAt()))
        .param("by", offer.answeredBy())
        .param("expires", at(offer.expiresAt()))
        .update();
  }

  @Override
  public boolean update(PriceOffer offer) {
    int changed =
        jdbc.sql(
                """
                update bargaining.offer
                set state = :state, counter = :counter, reply = :reply, agreed = :agreed,
                    answered_at = :answered, answered_by = :by, expires_at = :expires,
                    version = version + 1
                where id = :id and version = :version
                """)
            .param("id", offer.id())
            .param("version", offer.version())
            .param("state", offer.state().name())
            .param("counter", offer.counter())
            .param("reply", offer.reply())
            .param("agreed", offer.agreed())
            .param("answered", at(offer.answeredAt()))
            .param("by", offer.answeredBy())
            .param("expires", at(offer.expiresAt()))
            .update();
    return changed == 1;
  }

  @Override
  public Optional<PriceOffer> byId(UUID id) {
    return jdbc.sql("select " + COLUMNS + " from bargaining.offer where id = :id")
        .param("id", id)
        .query(JdbcPriceOffers::offer)
        .optional();
  }

  @Override
  public List<PriceOffer> ofAccount(UUID accountId) {
    return jdbc.sql(
            "select "
                + COLUMNS
                + " from bargaining.offer where account_id = :account"
                + " order by created_at desc, id")
        .param("account", accountId)
        .query(JdbcPriceOffers::offer)
        .list();
  }

  @Override
  public List<PriceOffer> all(boolean openOnly, int limit) {
    return jdbc.sql(
            "select "
                + COLUMNS
                + " from bargaining.offer"
                + (openOnly ? " where " + LIVE : "")
                + " order by created_at desc, id limit :limit")
        .param("limit", limit)
        .query(JdbcPriceOffers::offer)
        .list();
  }

  @Override
  public int countOf(UUID accountId, UUID cymbalId) {
    return jdbc.sql(
            """
            select count(*) from bargaining.offer
            where account_id = :account and cymbal_id = :cymbal
            """)
        .param("account", accountId)
        .param("cymbal", cymbalId)
        .query(Integer.class)
        .single();
  }

  @Override
  public int openOf(UUID accountId) {
    return jdbc.sql(
            """
            select count(*) from bargaining.offer
            where account_id = :account and state in ('PENDING', 'COUNTERED')
            """)
        .param("account", accountId)
        .query(Integer.class)
        .single();
  }

  @Override
  public Optional<PriceOffer> agreedOn(UUID cymbalId) {
    return jdbc.sql(
            "select "
                + COLUMNS
                + " from bargaining.offer where cymbal_id = :cymbal and state = 'ACCEPTED'")
        .param("cymbal", cymbalId)
        .query(JdbcPriceOffers::offer)
        .optional();
  }

  @Override
  public List<PriceOffer> due(Instant now) {
    return jdbc.sql(
            "select "
                + COLUMNS
                + " from bargaining.offer where "
                + LIVE
                + " and expires_at <= :now for update skip locked")
        .param("now", at(now))
        .query(JdbcPriceOffers::offer)
        .list();
  }

  @Override
  public void forget(UUID accountId) {
    jdbc.sql("delete from bargaining.offer where account_id = :account")
        .param("account", accountId)
        .update();
  }

  @Override
  public OfferRules rules() {
    return jdbc.sql("select enabled, minimum_percent from bargaining.setting")
        .query((rs, _) -> new OfferRules(rs.getBoolean("enabled"), rs.getInt("minimum_percent")))
        .optional()
        .orElse(OfferRules.FIRST);
  }

  @Override
  public void saveRules(OfferRules rules, String by, Instant at) {
    jdbc.sql(
            """
            insert into bargaining.setting (id, enabled, minimum_percent, updated_at, updated_by)
            values (1, :enabled, :minimum, :at, :by)
            on conflict (id) do update set enabled = excluded.enabled,
                minimum_percent = excluded.minimum_percent, updated_at = excluded.updated_at,
                updated_by = excluded.updated_by
            """)
        .param("enabled", rules.enabled())
        .param("minimum", rules.minimumPercent())
        .param("at", at(at))
        .param("by", by)
        .update();
  }

  @Override
  public boolean fixed(UUID cymbalId) {
    return !fixedAmong(List.of(cymbalId)).isEmpty();
  }

  @Override
  public Set<UUID> fixedAmong(Collection<UUID> cymbalIds) {
    if (cymbalIds.isEmpty()) {
      return Set.of();
    }
    return new HashSet<>(
        jdbc.sql("select cymbal_id from bargaining.fixed_price where cymbal_id in (:ids)")
            .param("ids", cymbalIds)
            .query(UUID.class)
            .list());
  }

  @Override
  public void fix(UUID cymbalId, String by, Instant at) {
    jdbc.sql(
            """
            insert into bargaining.fixed_price (cymbal_id, fixed_at, fixed_by)
            values (:cymbal, :at, :by)
            on conflict do nothing
            """)
        .param("cymbal", cymbalId)
        .param("at", at(at))
        .param("by", by)
        .update();
  }

  @Override
  public void unfix(UUID cymbalId) {
    jdbc.sql("delete from bargaining.fixed_price where cymbal_id = :cymbal")
        .param("cymbal", cymbalId)
        .update();
  }

  private static PriceOffer offer(ResultSet rs, int row) throws SQLException {
    return new PriceOffer(
        rs.getObject("id", UUID.class),
        rs.getObject("account_id", UUID.class),
        rs.getObject("cymbal_id", UUID.class),
        rs.getString("cymbal_name"),
        rs.getBigDecimal("asked"),
        rs.getString("currency"),
        rs.getBigDecimal("amount"),
        rs.getString("message"),
        OfferState.valueOf(rs.getString("state")),
        rs.getBigDecimal("counter"),
        rs.getString("reply"),
        rs.getBigDecimal("agreed"),
        instant(rs, "created_at"),
        instant(rs, "answered_at"),
        rs.getString("answered_by"),
        instant(rs, "expires_at"),
        rs.getInt("version"));
  }

  private static Instant instant(ResultSet rs, String column) throws SQLException {
    OffsetDateTime value = rs.getObject(column, OffsetDateTime.class);
    return value == null ? null : value.toInstant();
  }

  private static OffsetDateTime at(Instant instant) {
    return instant == null ? null : instant.atOffset(ZoneOffset.UTC);
  }
}
