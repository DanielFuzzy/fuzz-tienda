package com.cymbalvault.currency.api;

import java.util.Optional;

/** The currency the owner wants totals in. */
public interface ReportingCurrency {

  /** Empty until the owner has chosen one. */
  Optional<String> current();
}
