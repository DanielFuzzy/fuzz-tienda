package com.cymbalvault.showroom.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;

import com.cymbalvault.showroom.application.ShopPrivacy;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class PrivacyPropertiesTest {

  @Test
  void saysWhoIsResponsible() {
    assertThat(
            new PrivacyProperties(" Shop ", "Street 1, City ", " privacy@shop.example ").privacy())
        .isEqualTo(new ShopPrivacy("Shop", "Street 1, City", "privacy@shop.example"));
  }

  @ParameterizedTest
  @CsvSource({
    ", Street 1, privacy@shop.example",
    "Shop, , privacy@shop.example",
    "Shop, Street 1,",
    "Shop, Street 1, privacy at shop",
    "change-me, Street 1, privacy@shop.example",
    "change-me, change-me, change-me",
    ",,"
  })
  void saysNothingWhileAPartIsMissing(String name, String address, String email) {
    assertThat(new PrivacyProperties(name, address, email).privacy())
        .isEqualTo(ShopPrivacy.UNKNOWN);
  }
}
