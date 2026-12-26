package com.cymbalvault.aiingestion.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ApprovedSendersTest {

  private final ApprovedSenders senders =
      new ApprovedSenders(List.of(" Ana@Example.com", "@ebay.com", "change-me", "", "@"));

  @Test
  void includesCompleteAddressesAndWholeDomains() {
    assertThat(senders.entries()).containsExactly("ana@example.com", "@ebay.com");
    assertThat(senders.include("ana@example.com")).isTrue();
    assertThat(senders.include("ebay@ebay.com")).isTrue();
  }

  @ParameterizedTest
  @ValueSource(
      strings = {"bob@example.com", "a@notebay.com", "a@mail.ebay.com", "a@ebay.com.evil.test"})
  void includesNobodyElse(String address) {
    assertThat(senders.include(address)).isFalse();
  }

  @Test
  void findsTheRealAddressBehindAName() {
    assertThat(ApprovedSenders.addressIn("ANA@example.com")).contains("ana@example.com");
    assertThat(ApprovedSenders.addressIn("Ana <ana@example.com>")).contains("ana@example.com");
    assertThat(ApprovedSenders.addressIn("\"ana@example.com\" <evil@evil.test>"))
        .contains("evil@evil.test");
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "",
        "Ana",
        "<evil@evil.test> <ana@example.com>",
        "evil@evil.test, ana@example.com",
        "<evil@evil.test, ana@example.com>",
        "evil@evil.test@example.com"
      })
  void rejectsWhatIsNotExactlyOneAddress(String from) {
    assertThat(ApprovedSenders.addressIn(from)).isEmpty();
    assertThat(ApprovedSenders.addressIn(null)).isEmpty();
  }
}
