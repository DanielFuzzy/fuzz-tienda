package com.cymbalvault.sales.api;

import java.util.Locale;
import java.util.UUID;

/** Lets another module have a listing written. It stays a draft that only the owner can approve. */
public interface ListingPreparation {

  UUID start(UUID cymbalId, Locale language);
}
