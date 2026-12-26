package com.cymbalvault.aiingestion.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class OrderNumberTest {

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      value = {
        "Your order 14-12345-67890 is on its way | 14-12345-67890",
        "Order number: AB-99812 | AB-99812",
        "ORDER #1002345. Thank you | 1002345",
        "Número de pedido: 702-1234567-7654321 | 702-1234567-7654321",
        "Pedido n.º 48213 confirmado | 48213",
        "In order to help you, order no. r7788x9 | R7788X9"
      })
  void findsTheNumber(String text, String number) {
    assertThat(OrderNumber.findIn(text)).contains(number);
  }

  @Test
  void findsANumberOnTheNextLine() {
    assertThat(OrderNumber.findIn("Order number\n123456789")).contains("123456789");
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "",
        "Order confirmed",
        "Order date 2026-12-20",
        "Order 2026-12-20",
        "Call 14-12345-678901",
        "Border 123456"
      })
  void ratherFindsNothing(String text) {
    assertThat(OrderNumber.findIn(text)).isEmpty();
  }
}
