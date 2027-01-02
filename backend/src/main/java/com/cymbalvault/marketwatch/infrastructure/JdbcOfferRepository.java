package com.cymbalvault.marketwatch.infrastructure;

import static com.cymbalvault.marketwatch.infrastructure.Sql.instant;
import static com.cymbalvault.marketwatch.infrastructure.Sql.utc;
import static com.cymbalvault.marketwatch.infrastructure.Sql.uuid;

import com.cymbalvault.marketwatch.domain.Decision;
import com.cymbalvault.marketwatch.domain.DiscoveredOffer;
import com.cymbalvault.marketwatch.domain.ImportQuote.Box;
import com.cymbalvault.marketwatch.domain.Listing;
import com.cymbalvault.marketwatch.domain.OfferRepository;
import com.cymbalvault.marketwatch.domain.Proposal;
import com.cymbalvault.marketwatch.domain.QuoteCorrection;
import com.cymbalvault.marketwatch.domain.Review;
import com.cymbalvault.marketwatch.domain.ReviewState;
import java.sql.Types;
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
                  content_removed_at, shipping_to_country, shipping_to_postal_code,
                  listed_as)
                values (:id, :provider, :marketplace, :externalId, :url, :title, :imageUrl,
                  :category, :condition, :conditionText, :price, :currency, :shippingCost,
                  :shippingCurrency, :formats, :itemCountry, :listedAt, :endsAt, :availability,
                  :firstSeen, :lastSeen, :lastChecked, :firstExecution, :removed,
                  :shippingToCountry, :shippingToPostalCode, :listedAs)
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
              last_checked_at = :lastChecked, content_removed_at = :removed,
              shipping_to_country = :shippingToCountry,
              shipping_to_postal_code = :shippingToPostalCode, listed_as = :listedAs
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
  public void correct(QuoteCorrection correction) {
    if (correction.empty()) {
      jdbc.sql("delete from marketwatch.quote_correction where offer_id = :offer")
          .param("offer", correction.offerId())
          .update();
      return;
    }
    Box box = correction.box();
    jdbc.sql(
            """
            insert into marketwatch.quote_correction (offer_id, diameter_inches, weight_grams,
              box_length_cm, box_width_cm, box_height_cm, made_in, changed_at)
            values (:offer, :diameter, :grams, :length, :width, :height, :madeIn, :changed)
            on conflict (offer_id) do update set diameter_inches = excluded.diameter_inches,
              weight_grams = excluded.weight_grams, box_length_cm = excluded.box_length_cm,
              box_width_cm = excluded.box_width_cm, box_height_cm = excluded.box_height_cm,
              made_in = excluded.made_in, changed_at = excluded.changed_at
            """)
        .param("offer", correction.offerId())
        .param("diameter", correction.diameterInches(), Types.NUMERIC)
        .param("grams", correction.grams(), Types.INTEGER)
        .param("length", box == null ? null : box.length(), Types.NUMERIC)
        .param("width", box == null ? null : box.width(), Types.NUMERIC)
        .param("height", box == null ? null : box.height(), Types.NUMERIC)
        .param("madeIn", correction.madeIn())
        .param("changed", utc(correction.changedAt()))
        .update();
  }

  @Override
  public Optional<Proposal> proposal(UUID offerId) {
    return jdbc.sql(
            "select offer_id as id, "
                + OfferRows.PROPOSAL
                + " from marketwatch.proposal pr where pr.offer_id = :id")
        .param("id", offerId)
        .query((rs, _) -> OfferRows.proposal(rs))
        .optional();
  }

  @Override
  public void keep(Proposal proposal) {
    jdbc.sql(
            """
            insert into marketwatch.proposal (offer_id, amount, currency, sent_at, answer,
              answered_at)
            values (:offer, :amount, :currency, :sent, :answer, :answered)
            on conflict (offer_id) do update set amount = excluded.amount,
              currency = excluded.currency, sent_at = excluded.sent_at,
              answer = excluded.answer, answered_at = excluded.answered_at
            """)
        .param("offer", proposal.offerId())
        .param("amount", proposal.amount())
        .param("currency", proposal.currency())
        .param("sent", utc(proposal.sentAt()))
        .param("answer", proposal.answer().name())
        .param("answered", utc(proposal.answeredAt()), Types.TIMESTAMP_WITH_TIMEZONE)
        .update();
  }

  @Override
  public void removeProposal(UUID offerId) {
    jdbc.sql("delete from marketwatch.proposal where offer_id = :id").param("id", offerId).update();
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
    jdbc.sql(
            """
            update marketwatch.screening s set word = null from marketwatch.offer o
            where s.offer_id = o.id and o.provider = :provider and o.last_seen_at < :since
              and s.word is not null
            """)
        .param("provider", provider)
        .param("since", utc(unseenSince))
        .update();
    return jdbc.sql(
            """
            update marketwatch.offer set url = null, title = null, image_url = null,
              condition = null, condition_text = null, price = null, currency = null,
              shipping_cost = null, shipping_currency = null, buying_formats = '',
              item_country = null, listed_at = null, ends_at = null, shipping_to_country = null,
              shipping_to_postal_code = null, listed_as = null, content_removed_at = :now
            where provider = :provider and last_seen_at < :since and content_removed_at is null
            """)
        .param("provider", provider)
        .param("since", utc(unseenSince))
        .param("now", utc(now))
        .update();
  }
}
