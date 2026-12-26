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
    IN_COLLECTION_NOT_FOR_SALE
  }

  public record Price(BigDecimal amount, String currency) {}

  /**
   * @param grade null when it was never assessed
   * @param price only for what can be bought
   * @param onItsWay bought and offered, but not here yet
   * @param expectedBy null unless a day was announced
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
      boolean onItsWay,
      LocalDate expectedBy,
      boolean cutOut,
      UUID photo) {}

  /**
   * @param backCutOut false also when the back was never photographed
   * @param description the text approved for buyers, or null
   * @param offerUrl where it can be bought, or null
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
      String offerUrl) {}

  private ShowroomViews() {}
}
