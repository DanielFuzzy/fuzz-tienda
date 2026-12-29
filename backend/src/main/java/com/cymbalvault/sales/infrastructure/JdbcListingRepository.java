package com.cymbalvault.sales.infrastructure;

import com.cymbalvault.sales.domain.ListingContent;
import com.cymbalvault.sales.domain.ListingRepository;
import com.cymbalvault.sales.domain.ListingStatus;
import com.cymbalvault.sales.domain.MarketplaceListing;
import com.cymbalvault.sales.domain.MarketplaceListing.AskedPrice;
import com.cymbalvault.sales.domain.MarketplaceListing.Change;
import com.cymbalvault.sales.domain.MarketplaceListing.Progress;
import com.cymbalvault.sales.domain.SaleCondition;
import com.cymbalvault.shared.domain.Money;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcListingRepository implements ListingRepository {

  private final JdbcClient jdbc;

  JdbcListingRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public void add(MarketplaceListing listing) {
    write(
            """
            insert into sales.listing
                (id, cymbal_id, marketplace, provider, status, title, description, price, currency,
                 category, condition, location, url, created_at, updated_at, exported_at,
                 published_at, version)
            values
                (:id, :cymbal, 'FACEBOOK', 'ZAPLISTER', :status, :title, :description, :price,
                 :currency, :category, :condition, :location, :url, :createdAt, :updatedAt,
                 :exportedAt, :publishedAt, :version)
            """,
            listing)
        .param("cymbal", listing.cymbalId())
        .param("createdAt", utc(listing.createdAt()))
        .update();
    writeRest(listing);
  }

  @Override
  public void save(MarketplaceListing listing) {
    int changed =
        write(
                """
                update sales.listing set
                    status = :status, title = :title, description = :description, price = :price,
                    currency = :currency, category = :category, condition = :condition,
                    location = :location, url = :url, updated_at = :updatedAt,
                    exported_at = :exportedAt, published_at = :publishedAt, version = version + 1
                where id = :id and version = :version
                """,
                listing)
            .update();
    if (changed == 0) {
      throw new OptimisticLockingFailureException("Listing " + listing.id() + " has changed");
    }
    jdbc.sql("delete from sales.listing_photo where listing_id = :id")
        .param("id", listing.id())
        .update();
    writeRest(listing);
  }

  private JdbcClient.StatementSpec write(String sql, MarketplaceListing listing) {
    ListingContent content = listing.content();
    Progress progress = listing.progress();
    Money price = content.price();
    return jdbc.sql(sql)
        .param("id", listing.id())
        .param("version", listing.version())
        .param("status", progress.status().name())
        .param("title", content.title())
        .param("description", content.description())
        .param("price", price == null ? null : price.amount())
        .param("currency", price == null ? null : price.currency())
        .param("category", content.category())
        .param("condition", content.condition() == null ? null : content.condition().name())
        .param("location", content.location())
        .param("url", progress.url())
        .param("updatedAt", utc(progress.updatedAt()))
        .param("exportedAt", utc(progress.exportedAt()))
        .param("publishedAt", utc(progress.publishedAt()));
  }

  private void writeRest(MarketplaceListing listing) {
    int position = 0;
    for (UUID photo : listing.content().photos()) {
      jdbc.sql("insert into sales.listing_photo values (:id, :position, :media)")
          .param("id", listing.id())
          .param("position", position++)
          .param("media", photo)
          .update();
    }
    for (AskedPrice asked : listing.pullPrices()) {
      jdbc.sql(
              """
              insert into sales.asking_price (listing_id, price, currency, approved, at)
              values (:id, :price, :currency, :approved, :at)
              """)
          .param("id", listing.id())
          .param("price", asked.price().amount())
          .param("currency", asked.price().currency())
          .param("approved", asked.approved())
          .param("at", utc(asked.at()))
          .update();
    }
    for (Change change : listing.pullChanges()) {
      jdbc.sql(
              """
              insert into sales.listing_change (listing_id, status, note, at)
              values (:id, :status, :note, :at)
              """)
          .param("id", listing.id())
          .param("status", change.status().name())
          .param("note", change.note())
          .param("at", utc(change.at()))
          .update();
    }
  }

  @Override
  public Optional<MarketplaceListing> findById(UUID id) {
    return findAll().stream().filter(each -> each.id().equals(id)).findFirst();
  }

  @Override
  public List<MarketplaceListing> findAll() {
    Map<UUID, List<UUID>> photos = new HashMap<>();
    jdbc.sql("select * from sales.listing_photo order by listing_id, position")
        .query(rs -> {
          photos
              .computeIfAbsent(rs.getObject("listing_id", UUID.class), _ -> new ArrayList<>())
              .add(rs.getObject("media_id", UUID.class));
        });
    return jdbc.sql("select * from sales.listing order by updated_at desc, id")
        .query((rs, _) -> {
          UUID id = rs.getObject("id", UUID.class);
          return listing(rs, id, photos.getOrDefault(id, List.of()));
        })
        .list();
  }

  @Override
  public List<Change> history(UUID listingId) {
    return jdbc.sql("select * from sales.listing_change where listing_id = :id order by number")
        .param("id", listingId)
        .query((rs, _) ->
            new Change(
                ListingStatus.valueOf(rs.getString("status")),
                rs.getString("note"),
                instant(rs, "at")))
        .list();
  }

  @Override
  public List<AskedPrice> prices(UUID listingId) {
    return jdbc.sql("select * from sales.asking_price where listing_id = :id order by number")
        .param("id", listingId)
        .query((rs, _) ->
            new AskedPrice(
                new Money(rs.getBigDecimal("price"), rs.getString("currency")),
                rs.getBoolean("approved"),
                instant(rs, "at")))
        .list();
  }

  private static MarketplaceListing listing(ResultSet rs, UUID id, List<UUID> photos)
      throws SQLException {
    BigDecimal price = rs.getBigDecimal("price");
    String condition = rs.getString("condition");
    return new MarketplaceListing(
        id,
        rs.getObject("cymbal_id", UUID.class),
        instant(rs, "created_at"),
        new ListingContent(
            rs.getString("title"),
            rs.getString("description"),
            price == null ? null : new Money(price, rs.getString("currency")),
            rs.getString("category"),
            condition == null ? null : SaleCondition.valueOf(condition),
            rs.getString("location"),
            photos),
        new Progress(
            ListingStatus.valueOf(rs.getString("status")),
            instant(rs, "updated_at"),
            instant(rs, "exported_at"),
            instant(rs, "published_at"),
            rs.getString("url")),
        rs.getLong("version"));
  }

  private static Instant instant(ResultSet rs, String column) throws SQLException {
    OffsetDateTime value = rs.getObject(column, OffsetDateTime.class);
    return value == null ? null : value.toInstant();
  }

  private static OffsetDateTime utc(Instant instant) {
    return instant == null ? null : instant.atOffset(ZoneOffset.UTC);
  }
}
