package com.cymbalvault.pricing.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * What the rules made of the evidence on a day. Never edited: asking again gives a new one.
 *
 * @param cymbalId the cymbal, or its draft until it is registered
 * @param price in the currency of the market, or null when there was too little evidence, like the
 *     range and the confidence
 */
public record PriceSuggestion(
    UUID id,
    UUID cymbalId,
    Market market,
    Instant suggestedAt,
    int methodVersion,
    BigDecimal lowest,
    BigDecimal price,
    BigDecimal highest,
    Confidence confidence,
    Inputs inputs,
    List<Evidence> evidence,
    List<Reason> reasons) {

  public enum Confidence {
    LOW,
    MEDIUM,
    HIGH
  }

  /** What the owner should know about the price. */
  public enum Reason {
    /** Nothing or too little is known, so there is no price. */
    TOO_LITTLE_EVIDENCE,
    FROM_SALES,
    /** Others ask for less than past sales brought in, so the price was lowered to theirs. */
    OTHERS_ASK_LESS,
    /** Others ask for more than past sales brought in. The price stays with the sales. */
    OTHERS_ASK_MORE,
    /** There were too few recent sales, so sales of more than two years ago are in it. */
    OLDER_SALES_COUNTED,
    /** Asking prices are in it, and buyers often pay less. */
    ASKING_PRICES_COUNTED,
    /** There were too few prices of this model, so similar ones are in it. */
    SIMILAR_COUNTED,
    NOT_ASSESSED,
    /** Nothing says what the damage takes off, so nothing was taken off. */
    DAMAGE_NOT_PRICED,
    /** Others of the model are for sale too, so the price is in the lower half of the range. */
    OTHERS_FOR_SALE,
    /** It didn't sell for the price it has had for a while. */
    NOT_SOLD_SO_FAR,
    BELOW_TARGET,
    BELOW_COST,
    COST_UNKNOWN,
    /** A new one costs the same or less. */
    NEW_ONE_IS_CHEAPER
  }

  /**
   * What was known about the cymbal. Null is unknown.
   *
   * @param model see {@link ModelIdentity#key}. Null in suggestions from before it was kept
   * @param defects how many are in its last assessment
   * @param sameModel how many others of the model are in the collection
   * @param sameModelForSale how many of those are for sale
   * @param offeredFor its price on the marketplace now, if it is published in this market
   * @param cost its total cost, in the currency of the market
   * @param target the lowest price that reaches the owner's target
   */
  public record Inputs(
      String model,
      String grade,
      int defects,
      int sameModel,
      int sameModelForSale,
      BigDecimal offeredFor,
      LocalDate offeredSince,
      BigDecimal cost,
      BigDecimal target) {

    boolean isFor(String otherModel, String otherGrade, int otherDefects) {
      return otherModel.equals(model)
          && Objects.equals(grade, otherGrade)
          && defects == otherDefects;
    }
  }

  /** Whether the same rules saw the same things, so that it says nothing new. */
  public boolean repeats(PriceSuggestion earlier) {
    return methodVersion == earlier.methodVersion
        && inputs.equals(earlier.inputs)
        && evidence.equals(earlier.evidence)
        && reasons.equals(earlier.reasons);
  }

  public boolean hasPrice() {
    return price != null;
  }
}
