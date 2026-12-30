package com.cymbalvault.showroom.application;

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
   * @param backCutOut false also when the back was never photographed
   * @param description the text approved for buyers, or null
   * @param offerUrl where it can be bought, or null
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
      String description,
      String offerUrl,
      List<Defect> defects) {}

  private ShowroomViews() {}
}
