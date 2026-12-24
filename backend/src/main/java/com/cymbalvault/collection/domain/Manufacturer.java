package com.cymbalvault.collection.domain;

import com.cymbalvault.shared.domain.Text;
import java.util.UUID;

/** A cymbal brand, such as Paiste or Zildjian. */
public record Manufacturer(UUID id, String name, String country) {

  public Manufacturer {
    name = Text.required(name, "Manufacturer name", 120);
    country = Text.optional(country, "Country", 80);
  }
}
