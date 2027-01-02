package com.cymbalvault.marketwatch.infrastructure;

import static com.cymbalvault.marketwatch.infrastructure.Sql.choice;
import static com.cymbalvault.marketwatch.infrastructure.Sql.utc;
import static com.cymbalvault.marketwatch.infrastructure.Sql.uuid;

import com.cymbalvault.marketwatch.domain.CymbalScreen;
import com.cymbalvault.marketwatch.domain.ListedAs;
import com.cymbalvault.marketwatch.domain.Screening;
import com.cymbalvault.marketwatch.domain.ScreeningRepository;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcScreeningRepository implements ScreeningRepository {

  /**
   * True for a find that is set aside, in a query with marketwatch.review as r. What the owner
   * decided about or confirmed never is.
   */
  static final String SET_ASIDE =
      """
      (r.state = 'NEW' and exists (select 1 from marketwatch.screening sc
         where sc.offer_id = r.offer_id and sc.reason is not null and sc.confirmed_at is null))
      """;

  /** True for a find that is surely a cymbal, by the rules or because the owner said so. */
  static final String CYMBAL =
      """
      exists (select 1 from marketwatch.screening sc
        where sc.offer_id = r.offer_id and (sc.cymbal or sc.confirmed_at is not null))
      """;

  private final JdbcClient jdbc;

  JdbcScreeningRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public List<Candidate> candidates(List<UUID> offerIds) {
    return jdbc.sql(
            """
            select o.id, o.title, o.listed_as,
              string_agg(concat_ws(' ', d.brand, d.model, d.keywords), ' ') as searched,
              o.category = 'CYMBALS' and coalesce(bool_and(d.category = 'CYMBALS'), true)
                as only_cymbals
            from marketwatch.offer o
            left join marketwatch.sighting s on s.offer_id = o.id
            left join marketwatch.subscription sub on sub.id = s.subscription_id
            left join marketwatch.search_definition d on d.id = sub.definition_id
            where o.id in (:ids) and o.content_removed_at is null
            group by o.id
            """)
        .param("ids", offerIds)
        .query((rs, _) ->
            new Candidate(
                uuid(rs, "id"),
                rs.getString("title"),
                choice(ListedAs.class, rs.getString("listed_as")),
                rs.getString("searched"),
                rs.getBoolean("only_cymbals")))
        .list();
  }

  @Override
  public List<UUID> unscreened(int rules, int limit) {
    return jdbc.sql(
            """
            select o.id from marketwatch.offer o
            left join marketwatch.screening sc on sc.offer_id = o.id
            where o.content_removed_at is null and (sc.rules is null or sc.rules < :rules)
            order by o.id limit :limit
            """)
        .param("rules", rules)
        .param("limit", limit)
        .query(UUID.class)
        .list();
  }

  @Override
  public void keep(UUID offerId, Screening screening, boolean cymbal, int rules) {
    jdbc.sql(
            """
            insert into marketwatch.screening (offer_id, reason, word, cymbal, rules)
            values (:offer, :reason, :word, :cymbal, :rules)
            on conflict (offer_id) do update
              set reason = excluded.reason, word = excluded.word,
                cymbal = excluded.cymbal, rules = excluded.rules
            """)
        .param("offer", offerId)
        .param("reason", screening == null ? null : screening.reason().name())
        .param("word", screening == null ? null : screening.word())
        .param("cymbal", cymbal)
        .param("rules", rules)
        .update();
  }

  @Override
  public void confirm(UUID offerId, Instant now) {
    jdbc.sql(
            """
            insert into marketwatch.screening (offer_id, rules, confirmed_at)
            values (:offer, :rules, :now)
            on conflict (offer_id) do update set confirmed_at = excluded.confirmed_at
            """)
        .param("offer", offerId)
        .param("rules", CymbalScreen.RULES)
        .param("now", utc(now))
        .update();
  }
}
