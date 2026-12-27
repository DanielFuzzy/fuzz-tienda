package com.cymbalvault.showroom.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

class ContactPropertiesTest {

  @ParameterizedTest
  @ValueSource(strings = {"5215550001111", "+52 1 555 000 1111", "0052-1-(555) 000.1111"})
  void understandsTheUsualWaysToWriteANumber(String written) {
    assertThat(new ContactProperties(written, null).contact().whatsapp())
        .isEqualTo("5215550001111");
  }

  @ParameterizedTest
  @NullSource
  @ValueSource(strings = {"", " ", "change-me", "555 0001", "call me", "0555 000 1111 222 333 444"})
  void leavesOutWhatIsNoNumber(String written) {
    assertThat(new ContactProperties(written, null).contact().whatsapp()).isNull();
  }

  @ParameterizedTest
  @CsvSource({
    "fuzz.example, fuzz.example",
    "https://m.me/fuzz.example, fuzz.example",
    "https://www.facebook.com/fuzz-example-100/, fuzz-example-100",
    "m.me/1000123, 1000123"
  })
  void understandsAPageOrALinkToIt(String written, String page) {
    assertThat(new ContactProperties(null, written).contact().messenger()).isEqualTo(page);
  }

  @ParameterizedTest
  @NullSource
  @ValueSource(
      strings = {"", "change-me", "https://evil.example/x", "https://m.me/a/b", "a b c", "x?ref=1"})
  void leavesOutWhatIsNoPage(String written) {
    assertThat(new ContactProperties(null, written).contact().messenger()).isNull();
  }
}
