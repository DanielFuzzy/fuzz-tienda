package com.cymbalvault.valuation.api;

import com.cymbalvault.shared.domain.Money;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

/** What the owner last thought a cymbal was worth. An estimate, never a price anybody offered. */
public interface LatestEstimates {

  record Estimate(Money amount, LocalDate valuedOn) {}

  Optional<Estimate> of(UUID cymbalId);
}
