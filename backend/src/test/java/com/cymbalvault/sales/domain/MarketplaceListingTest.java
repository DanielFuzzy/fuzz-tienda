package com.cymbalvault.sales.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cymbalvault.sales.api.ListingStatusChanged;
import com.cymbalvault.sales.domain.MarketplaceListing.AskedPrice;
import com.cymbalvault.sales.domain.MarketplaceListing.Change;
import com.cymbalvault.shared.domain.ConflictException;
import com.cymbalvault.shared.domain.Money;
import com.cymbalvault.shared.domain.RuleViolationException;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class MarketplaceListingTest {

  private static final Instant NOW = Instant.parse("2026-12-25T10:00:00Z");
  private static final UUID PHOTO = UUID.randomUUID();

  private static ListingContent content(String title, String price) {
    return new ListingContent(
        title,
        null,
        price == null ? null : new Money(new BigDecimal(price), "MXN"),
        "Musical Instruments",
        SaleCondition.GOOD,
        null,
        List.of(PHOTO));
  }

  private static MarketplaceListing listing(ListingStatus... reached) {
    MarketplaceListing listing =
        MarketplaceListing.draft(UUID.randomUUID(), content("Ride", "1500"), NOW);
    for (ListingStatus next : reached) {
      switch (next) {
        case READY -> listing.approve(NOW);
        case EXPORTED -> listing.exported(NOW);
        default -> listing.report(next, null, null, NOW);
      }
    }
    return listing;
  }

  @Test
  void goesFromDraftToSoldAndRemembersEveryStep() {
    MarketplaceListing listing = listing(ListingStatus.READY, ListingStatus.EXPORTED);
    assertThat(listing.progress().exportedAt()).isEqualTo(NOW);
    assertThat(listing.progress().publishedAt()).isNull();

    Instant later = NOW.plusSeconds(60);
    listing.report(ListingStatus.PUBLISHED, "https://www.facebook.com/item/1", null, later);
    listing.report(ListingStatus.RESERVED, null, "Ana, Friday", later);
    listing.report(ListingStatus.SOLD, null, null, later);
    assertThat(listing.progress().publishedAt()).isEqualTo(later);
    assertThat(listing.progress().url()).isEqualTo("https://www.facebook.com/item/1");
    assertThat(listing.pullChanges())
        .extracting(Change::status)
        .containsExactly(
            ListingStatus.DRAFT,
            ListingStatus.READY,
            ListingStatus.EXPORTED,
            ListingStatus.PUBLISHED,
            ListingStatus.RESERVED,
            ListingStatus.SOLD);
    assertThat(listing.pullEvents()).filteredOn(ListingStatusChanged.class::isInstance).hasSize(5);
    assertThat(listing.status().active()).isFalse();
  }

  @Test
  void nothingIsExportedOrPublishedWithoutApproval() {
    MarketplaceListing draft = listing();
    assertThatThrownBy(() -> draft.exported(NOW)).isInstanceOf(RuleViolationException.class);
    assertThatThrownBy(() -> draft.report(ListingStatus.PUBLISHED, null, null, NOW))
        .isInstanceOf(ConflictException.class);
    MarketplaceListing approved = listing(ListingStatus.READY);
    assertThatThrownBy(() -> approved.report(ListingStatus.PUBLISHED, null, null, NOW))
        .isInstanceOf(ConflictException.class);
  }

  @Test
  void aChangeNeedsANewApprovalButSavingTheSameDoesNot() {
    MarketplaceListing listing = listing(ListingStatus.READY);
    listing.edit(content("Ride", "1500"), NOW);
    assertThat(listing.status()).isEqualTo(ListingStatus.READY);
    listing.edit(content("Ride", "1400"), NOW);
    assertThat(listing.status()).isEqualTo(ListingStatus.DRAFT);
    MarketplaceListing published =
        listing(ListingStatus.READY, ListingStatus.EXPORTED, ListingStatus.PUBLISHED);
    assertThatThrownBy(() -> published.edit(content("Ride", "1"), NOW))
        .isInstanceOf(RuleViolationException.class);
  }

  @Test
  void aRefusedListingCanBeExportedAgain() {
    MarketplaceListing listing =
        listing(ListingStatus.READY, ListingStatus.EXPORTED, ListingStatus.FAILED);
    listing.exported(NOW);
    assertThat(listing.status()).isEqualTo(ListingStatus.EXPORTED);
  }

  @Test
  void approvalNeedsEverythingFacebookAsksFor() {
    MarketplaceListing listing =
        MarketplaceListing.draft(UUID.randomUUID(), content("Ride", null), NOW);
    assertThatThrownBy(() -> listing.approve(NOW)).hasMessageContaining("price");
    assertThatThrownBy(() -> content("Ride", "0")).hasMessageContaining("more than zero");
    assertThatThrownBy(() -> content("x".repeat(100), "1")).hasMessageContaining("99");
  }

  @Test
  void everyAskingPriceIsKept() {
    MarketplaceListing listing = listing();
    listing.edit(content("Ride", "1500"), NOW);
    listing.edit(content("My ride", "1500"), NOW);
    listing.edit(content("My ride", "1400"), NOW);
    listing.approve(NOW);
    assertThatThrownBy(() -> listing.reprice(mxn("1"), NOW)).isInstanceOf(ConflictException.class);
    listing.exported(NOW);
    listing.report(ListingStatus.PUBLISHED, null, null, NOW);
    listing.reprice(mxn("1200"), NOW);
    listing.reprice(mxn("1200"), NOW);
    assertThat(listing.status()).isEqualTo(ListingStatus.PUBLISHED);
    assertThat(listing.pullPrices())
        .containsExactly(
            new AskedPrice(mxn("1500"), false, NOW),
            new AskedPrice(mxn("1400"), false, NOW),
            new AskedPrice(mxn("1400"), true, NOW),
            new AskedPrice(mxn("1200"), true, NOW));
    assertThat(listing.pullPrices()).isEmpty();
  }

  @Test
  void aSaleEndsAListingWhereverItStands() {
    MarketplaceListing approved = listing(ListingStatus.READY);
    approved.sold(NOW);
    assertThat(approved.status()).isEqualTo(ListingStatus.SOLD);
    assertThatThrownBy(() -> approved.sold(NOW)).isInstanceOf(ConflictException.class);
    MarketplaceListing draft = listing();
    draft.sold(NOW);
    assertThat(draft.status()).as("nobody saw it").isEqualTo(ListingStatus.REMOVED);
  }

  private static Money mxn(String amount) {
    return new Money(new BigDecimal(amount), "MXN");
  }

  @Test
  void suggestedConditionIsNeverBetterThanTheRecord() {
    assertThat(SaleCondition.suggest("MINT", Set.of())).isEqualTo(SaleCondition.LIKE_NEW);
    assertThat(SaleCondition.suggest("EXCELLENT", Set.of("SCRATCH"))).isEqualTo(SaleCondition.GOOD);
    assertThat(SaleCondition.suggest("EXCELLENT", Set.of("CRACK"))).isEqualTo(SaleCondition.FAIR);
    assertThat(SaleCondition.suggest("POOR", Set.of())).isEqualTo(SaleCondition.FAIR);
    assertThat(SaleCondition.suggest(null, Set.of())).isNull();
  }

  @Test
  void setupWantsACompleteFolderAndEachContentOnce() {
    assertThat(new SellingSetup(null, null, null, "/Users/ana/Zap/", null).photoFolder())
        .isEqualTo("/Users/ana/Zap");
    assertThat(new SellingSetup(null, null, null, "C:\\Zap\\", null).photoFolder())
        .isEqualTo("C:\\Zap");
    assertThatThrownBy(() -> new SellingSetup(null, null, null, "Zap", null))
        .isInstanceOf(RuleViolationException.class);
    var twice =
        List.of(
            new ExportTemplate.Column("a", ExportField.TITLE),
            new ExportTemplate.Column("b", ExportField.TITLE));
    assertThatThrownBy(() -> new ExportTemplate(twice, ','))
        .isInstanceOf(RuleViolationException.class);
  }
}
