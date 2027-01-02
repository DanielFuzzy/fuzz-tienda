package com.cymbalvault.marketwatch.infrastructure;

import static com.cymbalvault.marketwatch.infrastructure.Sql.choice;
import static com.cymbalvault.marketwatch.infrastructure.Sql.utc;
import static com.cymbalvault.marketwatch.infrastructure.Sql.uuid;

import com.cymbalvault.marketwatch.domain.CymbalScreen;
import com.cymbalvault.marketwatch.domain.EquipmentCategory;
import com.cymbalvault.marketwatch.domain.LeftOut;
import com.cymbalvault.marketwatch.domain.ListedAs;
import com.cymbalvault.marketwatch.domain.Screening;
import com.cymbalvault.marketwatch.domain.ScreeningRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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

  /**
   * True for a find that is surely a cymbal, by the rules or because the owner said so. Bringing
   * back a find with an own word says nothing about it.
   */
  static final String CYMBAL =
      """
      exists (select 1 from marketwatch.screening sc
        where sc.offer_id = r.offer_id and (sc.cymbal
          or sc.confirmed_at is not null and sc.reason in ('TITLE_WORD', 'LISTED_ELSEWHERE')))
      """;

  private final JdbcClient jdbc;

  JdbcScreeningRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public List<Candidate> candidates(List<UUID> offerIds) {
    Map<UUID, Candidate> found = new LinkedHashMap<>();
    jdbc.sql(
            """
            select distinct o.id, o.title, o.listed_as, o.category, d.id as definition_id,
              d.category as search_category, d.left_out,
              concat_ws(' ', d.brand, d.model, d.keywords) as words
            from marketwatch.offer o
            left join marketwatch.sighting s on s.offer_id = o.id
            left join marketwatch.subscription sub on sub.id = s.subscription_id
            left join marketwatch.search_definition d on d.id = sub.definition_id
            where o.id in (:ids) and o.content_removed_at is null
            order by o.id, d.id
            """)
        .param("ids", offerIds)
        .query(rs -> {
          Candidate find = found.get(uuid(rs, "id"));
          if (find == null) {
            find =
                new Candidate(
                    uuid(rs, "id"),
                    rs.getString("title"),
                    choice(ListedAs.class, rs.getString("listed_as")),
                    choice(EquipmentCategory.class, rs.getString("category")),
                    new ArrayList<>());
            found.put(find.offerId(), find);
          }
          if (rs.getObject("definition_id") != null) {
            find.searches()
                .add(
                    new FoundBy(
                        EquipmentCategory.valueOf(rs.getString("search_category")),
                        rs.getString("words"),
                        LeftOut.read(rs.getString("left_out"))));
          }
        });
    return List.copyOf(found.values());
  }

  @Override
  public List<UUID> foundBy(UUID definitionId) {
    return jdbc.sql(
            """
            select distinct o.id from marketwatch.offer o
            join marketwatch.sighting s on s.offer_id = o.id
            join marketwatch.subscription sub on sub.id = s.subscription_id
            where sub.definition_id = :definition and o.content_removed_at is null
            order by o.id
            """)
        .param("definition", definitionId)
        .query(UUID.class)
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
