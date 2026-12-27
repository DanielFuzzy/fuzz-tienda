package com.cymbalvault.gifts.domain;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

public interface GiftRepository {

  /** The latest first. */
  List<Campaign> all();

  Optional<Campaign> find(UUID id);

  /**
   * Until the end of the transaction nobody else can change the campaign or its claims. Whoever
   * gives a piece away has to call this before counting.
   */
  Optional<Campaign> lock(UUID id);

  void add(Campaign campaign);

  void update(Campaign campaign);

  Stock stock(Campaign campaign, Instant now);

  /** How many claims began after the given moment. */
  int heldSince(UUID campaignId, Instant since);

  Optional<Claim> claim(UUID id);

  Optional<Claim> claimOf(UUID campaignId, String visitor);

  /** By campaign. */
  Map<UUID, Claim> claimsOf(String visitor);

  /** The latest first. The code may be incomplete at its beginning, and null means any. */
  List<Claim> claims(String code, int limit);

  boolean codeExists(String code);

  void save(Claim claim);
}
