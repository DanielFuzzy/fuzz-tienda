package com.cymbalvault.marketwatch.infrastructure;

import static com.cymbalvault.marketwatch.infrastructure.Sql.choice;
import static com.cymbalvault.marketwatch.infrastructure.Sql.instant;
import static com.cymbalvault.marketwatch.infrastructure.Sql.name;
import static com.cymbalvault.marketwatch.infrastructure.Sql.utc;
import static com.cymbalvault.marketwatch.infrastructure.Sql.uuid;

import com.cymbalvault.marketwatch.domain.Availability;
import com.cymbalvault.marketwatch.domain.BuyingFormat;
import com.cymbalvault.marketwatch.domain.Destination;
import com.cymbalvault.marketwatch.domain.DiscoveredOffer;
import com.cymbalvault.marketwatch.domain.EquipmentCategory;
import com.cymbalvault.marketwatch.domain.ImportQuote.Box;
import com.cymbalvault.marketwatch.domain.ItemCondition;
import com.cymbalvault.marketwatch.domain.ListedAs;
import com.cymbalvault.marketwatch.domain.Listing;
import com.cymbalvault.marketwatch.domain.Proposal;
import com.cymbalvault.marketwatch.domain.QuoteCorrection;
import com.cymbalvault.marketwatch.domain.Screening;
import com.cymbalvault.marketwatch.domain.Verdict;
import com.cymbalvault.marketwatch.domain.VerdictReason;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/** Reads and writes the columns of marketwatch.offer. */
final class OfferRows {

  static final String PROPOSAL =
      """
      pr.amount as pr_amount, pr.currency as pr_currency, pr.sent_at as pr_sent_at,
        pr.answer as pr_answer, pr.answered_at as pr_answered_at
      """;

  private OfferRows() {}

  static DiscoveredOffer offer(ResultSet rs) throws SQLException {
    Availability availability = Availability.valueOf(rs.getString("availability"));
    Listing listing =
        rs.getObject("content_removed_at") != null
            ? null
            : new Listing(
                rs.getString("external_id"),
                rs.getString("url"),
                rs.getString("title"),
                rs.getString("image_url"),
                choice(ItemCondition.class, rs.getString("condition")),
                rs.getString("condition_text"),
                rs.getBigDecimal("price"),
                rs.getString("currency"),
                rs.getBigDecimal("shipping_cost"),
                rs.getString("shipping_currency"),
                BuyingFormat.read(rs.getString("buying_formats")),
                rs.getString("item_country"),
                instant(rs, "listed_at"),
                instant(rs, "ends_at"),
                availability,
                Destination.of(
                    rs.getString("shipping_to_country"), rs.getString("shipping_to_postal_code")),
                choice(ListedAs.class, rs.getString("listed_as")));
    return new DiscoveredOffer(
        uuid(rs, "id"),
        rs.getString("provider"),
        rs.getString("marketplace"),
        rs.getString("external_id"),
        choice(EquipmentCategory.class, rs.getString("category")),
        listing,
        availability,
        instant(rs, "first_seen_at"),
        instant(rs, "last_seen_at"),
        instant(rs, "last_checked_at"),
        uuid(rs, "first_execution_id"),
        instant(rs, "content_removed_at"));
  }

  static Map<String, Object> values(DiscoveredOffer o) {
    Listing l = o.listing();
    Map<String, Object> values = new HashMap<>();
    values.put("id", o.id());
    values.put("provider", o.provider());
    values.put("marketplace", o.marketplace());
    values.put("externalId", o.externalId());
    values.put("url", l == null ? null : l.url());
    values.put("title", l == null ? null : l.title());
    values.put("imageUrl", l == null ? null : l.imageUrl());
    values.put("category", name(o.category()));
    values.put("condition", l == null ? null : name(l.condition()));
    values.put("conditionText", l == null ? null : l.conditionText());
    values.put("price", l == null ? null : l.price());
    values.put("currency", l == null ? null : l.currency());
    values.put("shippingCost", l == null ? null : l.shippingCost());
    values.put("shippingCurrency", l == null ? null : l.shippingCurrency());
    values.put("formats", l == null ? "" : BuyingFormat.write(l.buyingFormats()));
    values.put("itemCountry", l == null ? null : l.itemCountry());
    Destination to = l == null ? null : l.shippingTo();
    values.put("shippingToCountry", to == null ? null : to.country());
    values.put("shippingToPostalCode", to == null ? null : to.postalCode());
    values.put("listedAt", l == null ? null : utc(l.listedAt()));
    values.put("endsAt", l == null ? null : utc(l.endsAt()));
    values.put("listedAs", l == null ? null : name(l.listedAs()));
    values.put("availability", o.availability().name());
    values.put("firstSeen", utc(o.firstSeenAt()));
    values.put("lastSeen", utc(o.lastSeenAt()));
    values.put("lastChecked", utc(o.lastCheckedAt()));
    values.put("firstExecution", o.firstExecutionId());
    values.put("removed", utc(o.contentRemovedAt()));
    return values;
  }

  /** The owner's correction of the quote, in a row joined with marketwatch.quote_correction. */
  static QuoteCorrection correction(ResultSet rs) throws SQLException {
    if (rs.getObject("qc_changed_at") == null) {
      return null;
    }
    BigDecimal length = rs.getBigDecimal("qc_box_length_cm");
    return new QuoteCorrection(
        uuid(rs, "id"),
        rs.getBigDecimal("qc_diameter_inches"),
        Sql.integer(rs, "qc_weight_grams"),
        length == null
            ? null
            : new Box(
                length, rs.getBigDecimal("qc_box_width_cm"), rs.getBigDecimal("qc_box_height_cm")),
        rs.getString("qc_made_in"),
        instant(rs, "qc_changed_at"));
  }

  /** The offer that the owner sent, in a row that has {@link #PROPOSAL}. */
  static Proposal proposal(ResultSet rs) throws SQLException {
    BigDecimal amount = rs.getBigDecimal("pr_amount");
    return amount == null
        ? null
        : new Proposal(
            uuid(rs, "id"),
            amount,
            rs.getString("pr_currency"),
            instant(rs, "pr_sent_at"),
            Proposal.Answer.valueOf(rs.getString("pr_answer")),
            instant(rs, "pr_answered_at"));
  }

  /** Why the find is set aside, or null, in a row that has set_aside, sc_reason and sc_word. */
  static Screening screening(ResultSet rs) throws SQLException {
    return rs.getBoolean("set_aside")
        ? new Screening(
            Screening.Reason.valueOf(rs.getString("sc_reason")), rs.getString("sc_word"))
        : null;
  }

  /** The owner's verdict in a row that has the columns of marketwatch.review. */
  static Verdict verdict(ResultSet rs) throws SQLException {
    boolean good = rs.getBoolean("good_deal");
    if (rs.wasNull()) {
      return null;
    }
    Set<VerdictReason> reasons = EnumSet.noneOf(VerdictReason.class);
    for (String reason : rs.getString("verdict_reasons").split(",")) {
      if (!reason.isEmpty()) {
        reasons.add(VerdictReason.valueOf(reason));
      }
    }
    return new Verdict(
        good,
        reasons,
        rs.getString("verdict_item"),
        rs.getBigDecimal("verdict_most"),
        rs.getString("verdict_currency"),
        instant(rs, "judged_at"));
  }

  static Map<String, Object> values(Verdict v) {
    Map<String, Object> values = new HashMap<>();
    values.put("good", v == null ? null : v.good());
    values.put(
        "reasons",
        v == null ? "" : v.reasons().stream().map(Enum::name).collect(Collectors.joining(",")));
    values.put("item", v == null ? null : v.item());
    values.put("most", v == null ? null : v.most());
    values.put("currency", v == null ? null : v.currency());
    values.put("judged", v == null ? null : utc(v.judgedAt()));
    return values;
  }
}
