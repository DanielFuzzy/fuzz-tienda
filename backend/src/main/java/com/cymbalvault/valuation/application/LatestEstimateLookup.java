package com.cymbalvault.valuation.application;

import com.cymbalvault.valuation.api.LatestEstimates;
import com.cymbalvault.valuation.domain.ValuationRepository;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;

@Service
class LatestEstimateLookup implements LatestEstimates {

  private final ValuationRepository valuations;

  LatestEstimateLookup(ValuationRepository valuations) {
    this.valuations = valuations;
  }

  @Override
  public Optional<Estimate> of(UUID cymbalId) {
    // The repository returns the latest first.
    return valuations.findAll().stream()
        .filter(each -> each.cymbalId().equals(cymbalId))
        .findFirst()
        .map(each -> new Estimate(each.details().amount(), each.details().valuedOn()));
  }
}
