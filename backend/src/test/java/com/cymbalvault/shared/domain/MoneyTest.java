package com.cymbalvault.shared.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class MoneyTest {

  @ParameterizedTest
  @CsvSource({
    "100,     USD, 0.92217,     EUR, 92.22",
    "10.05,   USD, 0.5,         EUR, 5.03",
    "120.50,  EUR, 163.77,      JPY, 19734",
    "15000,   JPY, 0.006106,    EUR, 91.59",
    "7,       EUR, 0.3333,      KWD, 2.333",
    "0,       USD, 0.9,         EUR, 0.00"
  })
  void convertsAndRoundsToTheDecimalsOfTheTarget(
      BigDecimal amount, String from, BigDecimal rate, String to, BigDecimal expected) {
    assertThat(new Money(amount, from).convert(rate, to)).isEqualTo(new Money(expected, to));
  }

  @Test
  void equalAmountsAreEqualHoweverTheyAreWritten() {
    assertThat(new Money(new BigDecimal("5"), "EUR"))
        .isEqualTo(new Money(new BigDecimal("5.000"), "EUR"));
  }

  @ParameterizedTest
  @CsvSource({"-1, EUR", "1.005, EUR", "1.5, JPY", "1000000000, EUR", "1, XXX", "1, EURO"})
  void refusesWhatIsNotMoney(BigDecimal amount, String currency) {
    assertThatThrownBy(() -> new Money(amount, currency))
        .isInstanceOf(RuleViolationException.class);
  }
}
