package com.cymbalvault.aiingestion.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.cymbalvault.acquisition.domain.AcquisitionSource;
import com.cymbalvault.collection.domain.ConditionGrade;
import com.cymbalvault.collection.domain.CymbalType;
import com.cymbalvault.collection.domain.DefectType;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class ProposalTest {

  @ParameterizedTest
  @CsvSource({
    "DIAMETER_INCHES, 18.0, 18",
    "DIAMETER_INCHES, 14.25, 14.25",
    "PRICE, 0, 0",
    "PRICE, 1200.50, 1200.5",
    "TYPE, crash, CRASH",
    "CURRENCY, usd, USD",
    "ACQUIRED_ON, 2024-05-17, 2024-05-17",
    "SELLER, ' Drum Shop ', Drum Shop"
  })
  void bringsValuesIntoTheirUsualForm(ProposedField field, String value, String expected) {
    assertThat(field.normalize(value)).contains(expected);
  }

  @ParameterizedTest
  @CsvSource({
    "DIAMETER_INCHES, 18 inches",
    "DIAMETER_INCHES, 180",
    "WEIGHT_GRAMS, 1450.5",
    "PRICE, '1.299,00'",
    "PRICE, -5",
    "PRICE, 1e9",
    "TYPE, TRIANGLE",
    "CURRENCY, $",
    "ACQUIRED_ON, 17.05.2024",
    "SELLER, ' '"
  })
  void dropsNonsense(ProposedField field, String value) {
    assertThat(field.normalize(value)).isEmpty();
  }

  @Test
  void suggestionWithoutEvidenceDoesNotExist() {
    assertThat(Proposal.of(ProposedField.SELLER, "Shop", Confidence.HIGH, null, " ")).isEmpty();
  }

  /** The names are repeated here because modules don't share their domain types. */
  @Test
  void choicesMatchTheOtherModules() {
    assertThat(ProposedField.TYPE.choices()).isEqualTo(names(CymbalType.values()));
    assertThat(ProposedField.CONDITION_GRADE.choices()).isEqualTo(names(ConditionGrade.values()));
    assertThat(ProposedField.DEFECT.choices()).isEqualTo(names(DefectType.values()));
    // OTHER needs a name that only the owner can give.
    assertThat(names(AcquisitionSource.values()))
        .containsAll(ProposedField.SOURCE.choices())
        .hasSize(ProposedField.SOURCE.choices().size() + 1);
  }

  private static List<String> names(Enum<?>[] values) {
    return Arrays.stream(values).map(Enum::name).toList();
  }
}
