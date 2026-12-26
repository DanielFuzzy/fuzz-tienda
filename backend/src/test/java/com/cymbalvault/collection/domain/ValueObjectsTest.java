package com.cymbalvault.collection.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cymbalvault.shared.domain.RuleViolationException;
import java.math.BigDecimal;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ValueObjectsTest {

  @Test
  void equalDiametersCompareEqualWhateverTheirScale() {
    assertThat(new Diameter(new BigDecimal("18"))).isEqualTo(new Diameter(new BigDecimal("18.00")));
  }

  @ParameterizedTest
  @ValueSource(strings = {"3.99", "80.01", "18.125"})
  void rejectsImplausibleDiameters(String inches) {
    assertThatThrownBy(() -> new Diameter(new BigDecimal(inches)))
        .isInstanceOf(RuleViolationException.class);
  }

  @Test
  void manufacturerNameIsTrimmedAndRequired() {
    assertThat(new Manufacturer(UUID.randomUUID(), " Paiste ", " ").name()).isEqualTo("Paiste");
    assertThat(new Manufacturer(UUID.randomUUID(), "Paiste", " ").country()).isNull();
    assertThatThrownBy(() -> new Manufacturer(UUID.randomUUID(), "  ", null))
        .isInstanceOf(RuleViolationException.class);
  }

  @ParameterizedTest
  @ValueSource(ints = {0, -5, 100_001})
  void rejectsImplausibleWeights(int grams) {
    assertThatThrownBy(() -> new CymbalSpecification(grams, null, null, null, null))
        .isInstanceOf(RuleViolationException.class);
  }
}
