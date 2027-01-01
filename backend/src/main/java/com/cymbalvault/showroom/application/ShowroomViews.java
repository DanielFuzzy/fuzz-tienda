package com.cymbalvault.showroom.application;

import com.cymbalvault.studio.api.PublishedShoots;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * What visitors without an account get to see. Every field is public on purpose. Never add where a
 * cymbal is kept, what it cost, or anything the owner wrote for themself.
 */
public final class ShowroomViews {

  public enum Availability {
    AVAILABLE_FOR_PURCHASE,
    RESERVED,
    IN_COLLECTION_NOT_FOR_SALE,
    /** It still stands in a case, but can no longer be bought. */
    SOLD
  }

  /**
   * @param amount as the owner has set it
   * @param converted the same in the other currencies of the shop, as far as rates are known
   */
  public record Price(BigDecimal amount, String currency, List<Converted> converted) {}

  /** Only for orientation. The price is the one that the owner has set. */
  public record Converted(BigDecimal amount, String currency, LocalDate rateDate) {}

  /**
   * Damage that the owner approved, so that buyers needn't look for it in the photos.
   *
   * @param type one of the kinds of damage
   * @param description where it is and how it looks, or null
   */
  public record Defect(String type, String description) {}

  /**
   * @param grade null when it was never assessed
   * @param price that of the listing, or else the one the owner approved for Mexico. Never for what
   *     is reserved or sold
   * @param recency 1 for the one that joined the collection last. Null where only one is asked for
   * @param cutOut whether there is a picture of the cymbal alone
   * @param photo the id of its best picture, or null
   */
  public record Exhibit(
      UUID id,
      String manufacturer,
      String productLine,
      String model,
      String type,
      BigDecimal diameterInches,
      String grade,
      Availability availability,
      Price price,
      Integer recency,
      boolean cutOut,
      UUID photo) {}

  /**
   * Where a whole cymbal is in one of its pictures, which can be shown without it and beside it
   * alone. So only the cymbal moves when it is played.
   *
   * @param photo the id of the picture
   * @param x left edge of the cymbal as a share of the picture. The others are shares too
   * @param rim how the cymbal lies in it, or null when nobody measured
   */
  public record Stage(
      UUID photo, double x, double y, double width, double height, PublishedShoots.Rim rim) {}

  /**
   * A recording of this very cymbal that the owner has approved.
   *
   * @param key what is played, the same for all cymbals
   * @param x where the stick strikes, as a share of the cymbal, or null when nothing strikes it
   * @param peaks for drawing it, from 0 to 100
   */
  public record Sound(
      UUID id, String key, String label, Double x, Double y, double seconds, List<Integer> peaks) {}

  /**
   * @param backCutOut false also when the back was never photographed
   * @param description the text approved for buyers, or null
   * @param offerUrl where it can be bought, or null
   * @param stage null when no approved picture has one
   * @param sounds empty when none is approved
   * @param defects of the latest assessment, empty when there are none
   */
  public record ExhibitDetail(
      Exhibit exhibit,
      String alloy,
      Integer weightGrams,
      Integer productionYear,
      String finish,
      boolean backCutOut,
      List<UUID> photos,
      Stage stage,
      List<Sound> sounds,
      String description,
      String offerUrl,
      List<Defect> defects) {}

  /** What an admin sees of every cymbal in the collection, also of those that are not on show. */
  public record Selling(UUID cymbalId, Availability availability, Asked price) {}

  /** As the owner has set it. */
  public record Asked(BigDecimal amount, String currency) {}

  private ShowroomViews() {}
}
