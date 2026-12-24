package com.cymbalvault.valuation.domain;

import com.cymbalvault.shared.domain.Money;
import com.cymbalvault.shared.domain.Text;
import java.time.LocalDate;
import java.util.Objects;

/** A similar cymbal on the market. What somebody asks is not yet what somebody pays. */
public record MarketListing(String title, String url, Kind kind, Money price, LocalDate seenOn) {

  public enum Kind {
    ASKED,
    SOLD
  }

  public MarketListing {
    title = Text.required(title, "Title", 300);
    url = Text.webAddress(url, "The listing address");
    Objects.requireNonNull(kind);
    Objects.requireNonNull(price);
    Objects.requireNonNull(seenOn);
  }
}
