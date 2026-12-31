package com.cymbalvault.marketwatch.infrastructure;

import static com.cymbalvault.marketwatch.infrastructure.Sql.instant;
import static com.cymbalvault.marketwatch.infrastructure.Sql.utc;
import static com.cymbalvault.marketwatch.infrastructure.Sql.uuid;

import com.cymbalvault.marketwatch.domain.Decision;
import com.cymbalvault.marketwatch.domain.DiscoveredOffer;
import com.cymbalvault.marketwatch.domain.Listing;
import com.cymbalvault.marketwatch.domain.OfferRepository;
import com.cymbalvault.marketwatch.domain.Review;
import com.cymbalvault.marketwatch.domain.ReviewState;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcOfferRepository implements OfferRepository {

  private final JdbcClient jdbc;

  JdbcOfferRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public Optional<DiscoveredOffer> find(UUID id) {
    return jdbc.sql("select * from marketwatch.offer where id = :id")
        .param("id", id)
        .query((rs, _) -> OfferRows.offer(rs))
        .optional();
  }

  @Override
  public Optional<DiscoveredOffer> lock(String provider, String marketplace, String externalId) {
    return jdbc.sql(
            """
            select * from marketwatch.offer
            where provider = :provider and marketplace = :marketplace and external_id = :external
            for update
            """)
        .param("provider", provider)
        .param("marketplace", marketplace)
        .param("external", externalId)
        .query((rs, _) -> OfferRows.offer(rs))
        .optional();
  }

  @Override
  public boolean add(DiscoveredOffer offer) {
    return jdbc.sql(
                """
                insert into marketwatch.offer (id, provider, marketplace, external_id, url, title,
                  image_url, category, condition, condition_text, price, currency, shipping_cost,
                  shipping_currency, buying_formats, item_country, listed_at, ends_at, availability,
                  first_seen_at, last_seen_at, last_checked_at, first_execution_id,
                  content_removed_at)
                values (:id, :provider, :marketplace, :externalId, :url, :title, :imageUrl,
                  :category, :condition, :conditionText, :price, :currency, :shippingCost,
                  :shippingCurrency, :formats, :itemCountry, :listedAt, :endsAt, :availability,
                  :firstSeen, :lastSeen, :lastChecked, :firstExecution, :removed)
                on conflict (provider, marketplace, external_id) do nothing
                """)
            .params(OfferRows.values(offer))
            .update()
        == 1;
  }

  @Override
  public void update(DiscoveredOffer offer) {
    jdbc.sql(
            """
            update marketwatch.offer set url = :url, title = :title, image_url = :imageUrl,
              condition = :condition, condition_text = :conditionText, price = :price,
              currency = :currency, shipping_cost = :shippingCost,
              shipping_currency = :shippingCurrency, buying_formats = :formats,
              item_country = :itemCountry, listed_at = :listedAt, ends_at = :endsAt,
              availability = :availability, last_seen_at = :lastSeen,
              last_checked_at = :lastChecked, content_removed_at = :removed
            where id = :id
            """)
        .params(OfferRows.values(offer))
        .update();
  }

  @Override
  public void sighted(UUID offerId, UUID subscriptionId, UUID executionId, Instant now) {
    jdbc.sql(
            """
            insert into marketwatch.sighting (offer_id, subscription_id, first_seen_at,
              last_seen_at, last_execution_id)
            values (:offer, :subscription, :now, :now, :execution)
            on conflict (offer_id, subscription_id) do update
              set last_seen_at = excluded.last_seen_at,
                  last_execution_id = excluded.last_execution_id
            """)
        .param("offer", offerId)
        .param("subscription", subscriptionId)
        .param("now", utc(now))
        .param("execution", executionId)
        .update();
  }

  @Override
  public void addSnapshot(UUID offerId, Listing listing, Instant now) {
    jdbc.sql(
            """
            insert into marketwatch.snapshot (id, offer_id, observed_at, price, currency,
              shipping_cost, shipping_currency, availability)
            values (:id, :offer, :now, :price, :currency, :shipping, :shippingCurrency,
              :availability)
            """)
        .param("id", UUID.randomUUID())
        .param("offer", offerId)
        .param("now", utc(now))
        .param("price", listing.price(), java.sql.Types.NUMERIC)
        .param("currency", listing.currency())
        .param("shipping", listing.shippingCost(), java.sql.Types.NUMERIC)
        .param("shippingCurrency", listing.shippingCurrency())
        .param("availability", listing.availability().name())
        .update();
  }

  @Override
  public int firstSeenBy(UUID executionId) {
    return jdbc.sql("select count(*) from marketwatch.offer where first_execution_id = :id")
        .param("id", executionId)
        .query(Integer.class)
        .single();
  }

  @Override
  public Optional<Review> review(UUID offerId) {
    return jdbc.sql("select * from marketwatch.review where offer_id = :id")
        .param("id", offerId)
        .query((rs, _) ->
            new Review(
                uuid(rs, "offer_id"),
                ReviewState.valueOf(rs.getString("state")),
                rs.getString("note"),
                OfferRows.verdict(rs),
                instant(rs, "changed_at"),
                rs.getLong("version")))
        .optional();
  }

  @Override
  public void add(Review review) {
    jdbc.sql(
            """
            insert into marketwatch.review (offer_id, state, note, changed_at, version)
            values (:offer, :state, :note, :changed, 0)
            """)
        .param("offer", review.offerId())
        .param("state", review.state().name())
        .param("note", review.note())
        .param("changed", utc(review.changedAt()))
        .update();
  }

  @Override
  public void update(Review review) {
    int changed =
        jdbc.sql(
                """
                update marketwatch.review set state = :state, note = :note, changed_at = :changed,
                  good_deal = :good, verdict_reasons = :reasons, verdict_item = :item,
                  verdict_most = :most, verdict_currency = :currency, judged_at = :judged,
                  version = version + 1
                where offer_id = :offer and version = :version
                """)
            .param("offer", review.offerId())
            .param("state", review.state().name())
            .param("note", review.note())
            .param("changed", utc(review.changedAt()))
            .params(OfferRows.values(review.verdict()))
            .param("version", review.version())
            .update();
    if (changed == 0) {
      throw new OptimisticLockingFailureException("The offer was changed in the meantime");
    }
  }

  @Override
  public void add(Decision decision) {
    jdbc.sql(
            """
            insert into marketwatch.decision (id, offer_id, action, reason, decided_at)
            values (:id, :offer, :action, :reason, :decided)
            """)
        .param("id", decision.id())
        .param("offer", decision.offerId())
        .param("action", decision.action().name())
        .param("reason", decision.reason())
        .param("decided", utc(decision.decidedAt()))
        .update();
  }

  @Override
  public List<UUID> watched(String provider, Instant checkedBefore, int limit) {
    return jdbc.sql(
            """
            select o.id from marketwatch.offer o
            join marketwatch.review r on r.offer_id = o.id
            where o.provider = :provider and r.state in ('SAVED', 'CONTACTED')
              and o.availability = 'AVAILABLE' and o.content_removed_at is null
              and o.last_checked_at < :before
            order by o.last_checked_at, o.id
            limit :limit
            """)
        .param("provider", provider)
        .param("before", utc(checkedBefore))
        .param("limit", limit)
        .query(UUID.class)
        .list();
  }

  @Override
  public int forget(String provider, Instant unseenSince, Instant now) {
    jdbc.sql(
            """
            delete from marketwatch.snapshot s using marketwatch.offer o
            where s.offer_id = o.id and o.provider = :provider and o.last_seen_at < :since
            """)
        .param("provider", provider)
        .param("since", utc(unseenSince))
        .update();
    return jdbc.sql(
            """
            update marketwatch.offer set url = null, title = null, image_url = null,
              condition = null, condition_text = null, price = null, currency = null,
              shipping_cost = null, shipping_currency = null, buying_formats = '',
              item_country = null, listed_at = null, ends_at = null, content_removed_at = :now
            where provider = :provider and last_seen_at < :since and content_removed_at is null
            """)
        .param("provider", provider)
        .param("since", utc(unseenSince))
        .param("now", utc(now))
        .update();
  }
}
