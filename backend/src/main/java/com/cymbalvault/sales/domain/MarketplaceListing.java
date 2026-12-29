package com.cymbalvault.sales.domain;

import com.cymbalvault.sales.api.ListingCreated;
import com.cymbalvault.sales.api.ListingStatusChanged;
import com.cymbalvault.shared.domain.AggregateRoot;
import com.cymbalvault.shared.domain.ConflictException;
import com.cymbalvault.shared.domain.Money;
import com.cymbalvault.shared.domain.RuleViolationException;
import com.cymbalvault.shared.domain.Text;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * The intention to sell one cymbal on a marketplace. Nothing leaves the vault before the owner has
 * approved it, and only the owner can say that it was published.
 */
public final class MarketplaceListing extends AggregateRoot {

  /** Facts besides the content. The last three are null until they happen. */
  public record Progress(
      ListingStatus status,
      Instant updatedAt,
      Instant exportedAt,
      Instant publishedAt,
      String url) {}

  /** One line of the history. */
  public record Change(ListingStatus status, String note, Instant at) {}

  /**
   * A price that stood in the listing.
   *
   * @param approved whether the owner stood by it, or only wrote it into a draft
   */
  public record AskedPrice(Money price, boolean approved, Instant at) {}

  private final UUID id;
  private final UUID cymbalId;
  private final Instant createdAt;
  private final long version;
  private final List<Change> newChanges = new ArrayList<>();
  private final List<AskedPrice> newPrices = new ArrayList<>();
  private ListingContent content;
  private Progress progress;

  /** For the repository. New ones come from {@link #draft}. */
  public MarketplaceListing(
      UUID id,
      UUID cymbalId,
      Instant createdAt,
      ListingContent content,
      Progress progress,
      long version) {
    this.id = id;
    this.cymbalId = cymbalId;
    this.createdAt = createdAt;
    this.content = content;
    this.progress = progress;
    this.version = version;
  }

  public static MarketplaceListing draft(UUID cymbalId, ListingContent content, Instant now) {
    MarketplaceListing listing =
        new MarketplaceListing(
            UUID.randomUUID(),
            cymbalId,
            now,
            content,
            new Progress(ListingStatus.DRAFT, now, null, null, null),
            0);
    listing.newChanges.add(new Change(ListingStatus.DRAFT, null, now));
    listing.remember(content.price(), false, now);
    listing.raise(new ListingCreated(UUID.randomUUID(), now, listing.id, cymbalId));
    return listing;
  }

  /** Whatever was approved before has to be approved again. */
  public void edit(ListingContent newContent, Instant now) {
    if (!progress.status().editable()) {
      throw new RuleViolationException(
          "listing_not_editable",
          "This listing is already published. Change it on the marketplace");
    }
    if (newContent.equals(content)) {
      return;
    }
    if (newContent.price() != null && !newContent.price().equals(content.price())) {
      remember(newContent.price(), false, now);
    }
    content = newContent;
    if (progress.status() == ListingStatus.DRAFT) {
      progress =
          new Progress(
              ListingStatus.DRAFT,
              now,
              progress.exportedAt(),
              progress.publishedAt(),
              progress.url());
    } else {
      move(ListingStatus.DRAFT, null, now);
    }
  }

  /**
   * Replaces the text. Before the publication that is an edit like any other. Afterwards the owner
   * has made the same change on the marketplace, so only the copy here follows.
   */
  public void rewrite(String description, Instant now) {
    ListingContent rewritten = content.withDescription(description);
    if (progress.status().editable()) {
      edit(rewritten, now);
    } else if (progress.status().active()) {
      content = rewritten;
      progress =
          new Progress(
              progress.status(),
              now,
              progress.exportedAt(),
              progress.publishedAt(),
              progress.url());
    } else {
      throw stateChanged();
    }
  }

  public void approve(Instant now) {
    if (progress.status() != ListingStatus.DRAFT) {
      throw stateChanged();
    }
    content.requireComplete();
    remember(content.price(), true, now);
    move(ListingStatus.READY, null, now);
  }

  public void requireExportable() {
    if (!progress.status().exportable()) {
      throw new RuleViolationException(
          "listing_not_approved", "Approve “" + content.title() + "” before exporting it");
    }
  }

  public void exported(Instant now) {
    requireExportable();
    progress = new Progress(progress.status(), now, now, progress.publishedAt(), progress.url());
    move(ListingStatus.EXPORTED, null, now);
  }

  /**
   * Records what the owner saw outside the vault.
   *
   * @param url the address of the published listing, or null to keep the known one
   */
  public void report(ListingStatus next, String url, String note, Instant now) {
    if (!progress.status().reportable().contains(next)) {
      throw stateChanged();
    }
    String address = Text.webAddress(url, "The listing address");
    progress =
        new Progress(
            progress.status(),
            now,
            progress.exportedAt(),
            next == ListingStatus.PUBLISHED && progress.publishedAt() == null
                ? now
                : progress.publishedAt(),
            address == null ? progress.url() : address);
    move(next, Text.optional(note, "Note", 500), now);
  }

  private void move(ListingStatus next, String note, Instant now) {
    progress =
        new Progress(next, now, progress.exportedAt(), progress.publishedAt(), progress.url());
    newChanges.add(new Change(next, note, now));
    raise(new ListingStatusChanged(UUID.randomUUID(), now, id, cymbalId, next.name()));
  }

  private static ConflictException stateChanged() {
    return new ConflictException(
        "listing_state_changed", "This listing is no longer in the expected state. Reload it");
  }

  /**
   * The owner has changed the price of the published listing on the marketplace, so the copy here
   * follows.
   */
  public void reprice(Money price, Instant now) {
    if (progress.status().editable() || !progress.status().active()) {
      throw stateChanged();
    }
    if (price.equals(content.price())) {
      return;
    }
    content = content.withPrice(price);
    remember(price, true, now);
    progress =
        new Progress(
            progress.status(), now, progress.exportedAt(), progress.publishedAt(), progress.url());
  }

  /** The cymbal was sold, by whatever way. What was never approved is withdrawn instead. */
  public void sold(Instant now) {
    if (!progress.status().active()) {
      throw stateChanged();
    }
    move(
        progress.status() == ListingStatus.DRAFT ? ListingStatus.REMOVED : ListingStatus.SOLD,
        null,
        now);
  }

  private void remember(Money price, boolean approved, Instant now) {
    if (price != null) {
      newPrices.add(new AskedPrice(price, approved, now));
    }
  }

  /** Prices that have to be added to the history, once. */
  public List<AskedPrice> pullPrices() {
    List<AskedPrice> prices = List.copyOf(newPrices);
    newPrices.clear();
    return prices;
  }

  /** What has to be added to the history, once. */
  public List<Change> pullChanges() {
    List<Change> changes = List.copyOf(newChanges);
    newChanges.clear();
    return changes;
  }

  public UUID id() {
    return id;
  }

  public UUID cymbalId() {
    return cymbalId;
  }

  public Instant createdAt() {
    return createdAt;
  }

  public ListingContent content() {
    return content;
  }

  public Progress progress() {
    return progress;
  }

  public ListingStatus status() {
    return progress.status();
  }

  public long version() {
    return version;
  }
}
