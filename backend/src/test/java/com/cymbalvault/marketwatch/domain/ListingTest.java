package com.cymbalvault.marketwatch.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Set;
import org.junit.jupiter.api.Test;

class ListingTest {

  private static final Set<String> EBAY = Set.of("ebay.com", "ebay.ca");

  @Test
  void keepsOnlyAddressesOfTheProvider() {
    assertThat(Listing.safeAddress("https://www.ebay.com/itm/123", EBAY))
        .isEqualTo("https://www.ebay.com/itm/123");
    assertThat(Listing.safeAddress("https://ebay.ca/itm/1", EBAY)).isNotNull();
    assertThat(Listing.safeAddress("http://www.ebay.com/itm/123", EBAY)).isNull();
    assertThat(Listing.safeAddress("https://ebay.com.evil.example/itm", EBAY)).isNull();
    assertThat(Listing.safeAddress("https://notebay.com/itm", EBAY)).isNull();
    assertThat(Listing.safeAddress("https://user@www.ebay.com/itm", EBAY)).isNull();
    assertThat(Listing.safeAddress("javascript:alert(1)", EBAY)).isNull();
    assertThat(Listing.safeAddress(null, EBAY)).isNull();
  }
}
