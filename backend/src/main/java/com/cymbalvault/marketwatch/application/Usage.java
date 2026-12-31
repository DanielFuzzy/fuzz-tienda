package com.cymbalvault.marketwatch.application;

import com.cymbalvault.marketwatch.application.DiscoveryProvider.Limits;
import com.cymbalvault.marketwatch.domain.UsageRepository;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Counts calls to providers and keeps each under its daily limit, with a margin. */
@Component
public class Usage {

  private final UsageRepository usage;
  private final Clock clock;

  Usage(UsageRepository usage, Clock clock) {
    this.usage = usage;
    this.clock = clock;
  }

  public LocalDate today() {
    return LocalDate.ofInstant(clock.instant(), ZoneOffset.UTC);
  }

  @Transactional(propagation = Propagation.REQUIRED)
  public void count(String provider, int calls) {
    if (calls > 0) {
      usage.add(provider, today(), calls);
    }
  }

  @Transactional(readOnly = true)
  public int today(String provider) {
    return usage.calls(provider, today());
  }

  /** Whether the given number of calls still fits today. */
  @Transactional(readOnly = true)
  public boolean allows(String provider, Limits limits, int calls) {
    return limits.dailyCalls() == null || today(provider) + calls <= limits.dailyCalls();
  }
}
