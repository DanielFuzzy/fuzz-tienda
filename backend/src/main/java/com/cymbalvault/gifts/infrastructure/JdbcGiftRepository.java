package com.cymbalvault.gifts.infrastructure;

import com.cymbalvault.gifts.domain.Campaign;
import com.cymbalvault.gifts.domain.Claim;
import com.cymbalvault.gifts.domain.Figure;
import com.cymbalvault.gifts.domain.GiftDetails;
import com.cymbalvault.gifts.domain.GiftRepository;
import com.cymbalvault.gifts.domain.Placement;
import com.cymbalvault.gifts.domain.Stock;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcGiftRepository implements GiftRepository {

  private final JdbcClient jdbc;

  JdbcGiftRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public List<Campaign> all() {
    return jdbc.sql("select * from gifts.campaign order by created_at desc, id")
        .query((rs, _) -> campaign(rs))
        .list();
  }

  @Override
  public Optional<Campaign> find(UUID id) {
    return jdbc.sql("select * from gifts.campaign where id = :id")
        .param("id", id)
        .query((rs, _) -> campaign(rs))
        .optional();
  }

  @Override
  public Optional<Campaign> lock(UUID id) {
    return jdbc.sql("select * from gifts.campaign where id = :id for update")
        .param("id", id)
        .query((rs, _) -> campaign(rs))
        .optional();
  }

  @Override
  public void add(Campaign campaign) {
    jdbc.sql(
            """
            insert into gifts.campaign (id, name, description, note, figure, picture_id,
              total_quantity, starts_at, ends_at, hold_hours, state, display_case, display_column,
              x, size, angle, created_at, updated_at, version)
            values (:id, :name, :description, :note, :figure, :picture, :total, :starts, :ends,
              :hold, :state, :case, :column, :x, :size, :angle, :created, :updated, 0)
            """)
        .params(values(campaign))
        .update();
  }

  @Override
  public void update(Campaign campaign) {
    int changed =
        jdbc.sql(
                """
                update gifts.campaign set name = :name, description = :description, note = :note,
                  figure = :figure, picture_id = :picture, total_quantity = :total,
                  starts_at = :starts, ends_at = :ends, hold_hours = :hold, state = :state,
                  display_case = :case, display_column = :column, x = :x, size = :size,
                  angle = :angle, updated_at = :updated, version = version + 1
                where id = :id and version = :version
                """)
            .params(values(campaign))
            .update();
    if (changed == 0) {
      throw new OptimisticLockingFailureException("The gift was changed in the meantime");
    }
  }

  @Override
  public Stock stock(Campaign campaign, Instant now) {
    return jdbc.sql(
            """
            select
              count(*) filter (where state = 'CONFIRMED' or (state = 'HELD' and held_until > :now))
                as reserved,
              count(*) filter (where state = 'DELIVERED') as delivered
            from gifts.claim where campaign_id = :id
            """)
        .param("id", campaign.id())
        .param("now", utc(now))
        .query((rs, _) ->
            new Stock(
                campaign.details().totalQuantity(), rs.getInt("reserved"), rs.getInt("delivered")))
        .single();
  }

  @Override
  public int heldSince(UUID campaignId, Instant since) {
    return jdbc.sql("select count(*) from gifts.claim where campaign_id = :id and held_at > :since")
        .param("id", campaignId)
        .param("since", utc(since))
        .query(Integer.class)
        .single();
  }

  @Override
  public Optional<Claim> claim(UUID id) {
    return jdbc.sql("select * from gifts.claim where id = :id")
        .param("id", id)
        .query((rs, _) -> claim(rs))
        .optional();
  }

  @Override
  public Optional<Claim> claimOf(UUID campaignId, String visitor) {
    return jdbc.sql(
            "select * from gifts.claim where campaign_id = :campaign and visitor = :visitor")
        .param("campaign", campaignId)
        .param("visitor", visitor)
        .query((rs, _) -> claim(rs))
        .optional();
  }

  @Override
  public Map<UUID, Claim> claimsOf(String visitor) {
    Map<UUID, Claim> claims = new HashMap<>();
    jdbc.sql("select * from gifts.claim where visitor = :visitor")
        .param("visitor", visitor)
        .query((rs, _) -> claim(rs))
        .list()
        .forEach(each -> claims.put(each.campaignId(), each));
    return claims;
  }

  @Override
  public List<Claim> claims(String code, int limit) {
    return jdbc.sql(
            """
            select * from gifts.claim
            where cast(:code as varchar) is null or right(code, length(:code)) = :code
            order by held_at desc, id limit :limit
            """)
        .param("code", code)
        .param("limit", limit)
        .query((rs, _) -> claim(rs))
        .list();
  }

  @Override
  public boolean codeExists(String code) {
    return jdbc.sql("select exists (select from gifts.claim where code = :code)")
        .param("code", code)
        .query(Boolean.class)
        .single();
  }

  @Override
  public void save(Claim claim) {
    jdbc.sql(
            """
            insert into gifts.claim (id, campaign_id, code, visitor, state, found_at, held_at,
              held_until, changed_at)
            values (:id, :campaign, :code, :visitor, :state, :found, :held, :until, :changed)
            on conflict (id) do update set state = excluded.state, held_at = excluded.held_at,
              held_until = excluded.held_until, changed_at = excluded.changed_at
            """)
        .param("id", claim.id())
        .param("campaign", claim.campaignId())
        .param("code", claim.code())
        .param("visitor", claim.visitor())
        .param("state", claim.state().name())
        .param("found", utc(claim.foundAt()))
        .param("held", utc(claim.heldAt()))
        .param("until", utc(claim.heldUntil()))
        .param("changed", utc(claim.changedAt()))
        .update();
  }

  private static Map<String, Object> values(Campaign campaign) {
    GiftDetails details = campaign.details();
    Placement placement = details.placement();
    Map<String, Object> values = new HashMap<>();
    values.put("id", campaign.id());
    values.put("name", details.name());
    values.put("description", details.description());
    values.put("note", details.note());
    values.put("figure", details.figure().name());
    values.put("picture", campaign.pictureId());
    values.put("total", details.totalQuantity());
    values.put("starts", utc(details.startsAt()));
    values.put("ends", utc(details.endsAt()));
    values.put("hold", details.holdHours());
    values.put("state", campaign.state().name());
    values.put("case", placement.displayCase());
    values.put("column", placement.column());
    values.put("x", placement.x());
    values.put("size", placement.size());
    values.put("angle", placement.angle());
    values.put("created", utc(campaign.createdAt()));
    values.put("updated", utc(campaign.updatedAt()));
    values.put("version", campaign.version());
    return values;
  }

  private static Campaign campaign(ResultSet rs) throws SQLException {
    return new Campaign(
        rs.getObject("id", UUID.class),
        new GiftDetails(
            rs.getString("name"),
            rs.getString("description"),
            rs.getString("note"),
            Figure.valueOf(rs.getString("figure")),
            rs.getInt("total_quantity"),
            instant(rs, "starts_at"),
            instant(rs, "ends_at"),
            rs.getInt("hold_hours"),
            new Placement(
                rs.getInt("display_case"),
                rs.getInt("display_column"),
                rs.getDouble("x"),
                rs.getDouble("size"),
                rs.getDouble("angle"))),
        rs.getObject("picture_id", UUID.class),
        Campaign.State.valueOf(rs.getString("state")),
        instant(rs, "created_at"),
        instant(rs, "updated_at"),
        rs.getLong("version"));
  }

  private static Claim claim(ResultSet rs) throws SQLException {
    return new Claim(
        rs.getObject("id", UUID.class),
        rs.getObject("campaign_id", UUID.class),
        rs.getString("code"),
        rs.getString("visitor"),
        Claim.State.valueOf(rs.getString("state")),
        instant(rs, "found_at"),
        instant(rs, "held_at"),
        instant(rs, "held_until"),
        instant(rs, "changed_at"));
  }

  private static Instant instant(ResultSet rs, String column) throws SQLException {
    return rs.getObject(column, OffsetDateTime.class).toInstant();
  }

  private static OffsetDateTime utc(Instant instant) {
    return instant.atOffset(ZoneOffset.UTC);
  }
}
