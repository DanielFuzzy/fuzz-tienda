package com.cymbalvault.marketwatch.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cymbalvault.shared.domain.RuleViolationException;
import java.math.BigDecimal;
import java.util.Set;
import org.junit.jupiter.api.Test;

class SearchCriteriaTest {

  @Test
  void cantLeaveOutWhatItSearchesFor() {
    assertThatThrownBy(() -> leavingOut("k custom")).isInstanceOf(RuleViolationException.class);
    assertThat(leavingOut("B8").leftOut().words()).containsExactly("B8");
  }

  private static SearchCriteria leavingOut(String word) {
    return new SearchCriteria(
        EquipmentCategory.CYMBALS,
        null,
        "Zildjian",
        "K Custom Dark",
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        new LeftOut(java.util.List.of(word)));
  }

  static SearchCriteria darkCrash() {
    return new SearchCriteria(
        EquipmentCategory.CYMBALS,
        null,
        "Zildjian",
        "K Custom Dark Crash",
        "18 in",
        ItemCondition.VERY_GOOD,
        null,
        new BigDecimal("220"),
        "usd",
        "us",
        "mx",
        "82000",
        Set.of(BuyingFormat.FIXED_PRICE));
  }

  @Test
  void tidiesWhatTheOwnerTyped() {
    SearchCriteria criteria = darkCrash();
    assertThat(criteria.currency()).isEqualTo("USD");
    assertThat(criteria.itemCountry()).isEqualTo("US");
    assertThat(criteria.shipsToCountry()).isEqualTo("MX");
    assertThat(criteria.words()).isEqualTo("Zildjian K Custom Dark Crash 18 in");
  }

  @Test
  void worksForEveryKindOfEquipment() {
    SearchCriteria microphone =
        new SearchCriteria(
            EquipmentCategory.MICROPHONES,
            "dynamic",
            "Shure",
            "SM7B",
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null);
    assertThat(microphone.words()).isEqualTo("Shure SM7B dynamic");
    assertThat(microphone.buyingFormats()).isEmpty();
  }

  @Test
  void refusesWhatCanNotBeSearched() {
    assertThatThrownBy(() ->
            new SearchCriteria(
                EquipmentCategory.DRUMS,
                " ",
                null,
                null,
                "14 in",
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null))
        .hasMessage("Enter keywords, a brand or a model");
    assertThatThrownBy(() ->
            new SearchCriteria(
                EquipmentCategory.DRUMS,
                "snare",
                null,
                null,
                null,
                null,
                BigDecimal.ONE,
                null,
                null,
                null,
                null,
                null,
                null))
        .isInstanceOf(RuleViolationException.class)
        .hasMessage("Choose the currency of the prices");
    assertThatThrownBy(() ->
            new SearchCriteria(
                EquipmentCategory.DRUMS,
                "snare",
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                "Mexico",
                null,
                null,
                null))
        .hasMessage("Item location needs a two-letter country code");
    assertThatThrownBy(() ->
            new SearchCriteria(
                EquipmentCategory.DRUMS,
                "snare",
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                "82000",
                null))
        .hasMessage("A postal code needs the country it belongs to");
  }
}
