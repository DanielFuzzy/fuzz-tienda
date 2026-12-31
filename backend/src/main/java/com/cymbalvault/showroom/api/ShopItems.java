package com.cymbalvault.showroom.api;

import com.cymbalvault.shared.domain.Money;
import java.util.Collection;
import java.util.Map;
import java.util.UUID;

/** What the shop offers right now, by the same rules that visitors see it by. */
public interface ShopItems {

  /**
   * @param available whether it can be bought now
   * @param price the exact one, never a converted one. Null when there is none
   * @param photoId its best picture, or null
   */
  record Item(UUID cymbalId, String name, boolean available, Money price, UUID photoId) {}

  /** Whatever is not on show is absent from the result. */
  Map<UUID, Item> find(Collection<UUID> cymbalIds);
}
