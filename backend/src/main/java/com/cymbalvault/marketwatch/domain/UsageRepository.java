package com.cymbalvault.marketwatch.domain;

import java.time.LocalDate;

/** Calls made to each provider, by day in UTC. Only what was really counted. */
public interface UsageRepository {

  void add(String provider, LocalDate day, int calls);

  int calls(String provider, LocalDate day);
}
