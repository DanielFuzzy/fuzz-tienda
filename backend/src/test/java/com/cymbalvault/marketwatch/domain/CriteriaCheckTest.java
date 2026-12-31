package com.cymbalvault.marketwatch.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.Set;
import org.junit.jupiter.api.Test;

class CriteriaCheckTest {

  private final SearchCriteria criteria = SearchCriteriaTest.darkCrash();

  private static Listing listing(
      String price, String currency, ItemCondition condition, String country) {
    return new Listing(
        "1",
        null,
        "A crash",
        null,
        condition,
        null,
        new BigDecimal(price),
        currency,
        null,
        null,
        Set.of(BuyingFormat.FIXED_PRICE),
        country,
        null,
        null,
        Availability.AVAILABLE);
  }

  @Test
  void keepsWhatFitsOrCanNotBeJudged() {
    assertThat(CriteriaCheck.misfit(criteria, listing("200", "USD", ItemCondition.EXCELLENT, "US")))
        .isEmpty();
    assertThat(CriteriaCheck.misfit(criteria, listing("200", "USD", ItemCondition.USED, "US")))
        .as("used says nothing about the grade")
        .isEmpty();
    assertThat(CriteriaCheck.misfit(criteria, listing("5000", "MXN", null, null)))
        .as("another currency is not compared")
        .isEmpty();
  }

  @Test
  void leavesOutWhatClearlyBreaksTheCriteria() {
    assertThat(CriteriaCheck.misfit(criteria, listing("250", "USD", null, null)))
        .contains("price above the range");
    assertThat(CriteriaCheck.misfit(criteria, listing("200", "USD", ItemCondition.GOOD, null)))
        .contains("condition below the minimum");
    assertThat(CriteriaCheck.misfit(criteria, listing("200", "USD", ItemCondition.FOR_PARTS, null)))
        .isPresent();
    assertThat(CriteriaCheck.misfit(criteria, listing("200", "USD", null, "JP")))
        .contains("item in another country");
  }

  @Test
  void ranksConditions() {
    assertThat(ItemCondition.NEW.atLeast(ItemCondition.VERY_GOOD)).contains(true);
    assertThat(ItemCondition.FAIR.atLeast(ItemCondition.VERY_GOOD)).contains(false);
    assertThat(ItemCondition.USED.atLeast(ItemCondition.VERY_GOOD)).isEmpty();
    assertThat(ItemCondition.USED.atLeast(ItemCondition.FOR_PARTS)).contains(true);
    assertThat(ItemCondition.FOR_PARTS.atLeast(ItemCondition.USED)).contains(false);
  }
}
