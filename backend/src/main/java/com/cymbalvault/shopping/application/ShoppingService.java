package com.cymbalvault.shopping.application;

import com.cymbalvault.shared.domain.RuleViolationException;
import com.cymbalvault.shopping.api.Carts;
import com.cymbalvault.shopping.domain.ShopEntry;
import com.cymbalvault.shopping.domain.ShopList;
import com.cymbalvault.shopping.domain.ShopLists;
import java.time.Clock;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * A person's favorites and cart. Only ids are kept: what a cymbal looks like and whether it can
 * still be bought is asked from the showroom each time, so nothing here can show what is no longer
 * public.
 */
@Service
public class ShoppingService implements Carts {

  private final ShopLists lists;
  private final Clock clock;

  ShoppingService(ShopLists lists, Clock clock) {
    this.lists = lists;
    this.clock = clock;
  }

  @Transactional(readOnly = true)
  public List<ShopEntry> list(UUID accountId, ShopList list) {
    return lists.of(accountId, list);
  }

  /** Adding what is there already changes nothing, so a second tap does no harm. */
  @Transactional
  public void add(UUID accountId, ShopList list, UUID cymbalId) {
    if (!lists.add(accountId, list, cymbalId, clock.instant())) {
      throw new RuleViolationException(
          "list_full", "A list holds at most " + list.longest() + " cymbals");
    }
  }

  @Transactional
  public void remove(UUID accountId, ShopList list, UUID cymbalId) {
    lists.remove(accountId, list, cymbalId);
  }

  @Override
  @Transactional(readOnly = true)
  public List<UUID> of(UUID accountId) {
    return lists.of(accountId, ShopList.CART).stream().map(ShopEntry::cymbalId).toList();
  }

  @Override
  @Transactional
  public void remove(UUID accountId, Collection<UUID> cymbalIds) {
    cymbalIds.forEach(each -> lists.remove(accountId, ShopList.CART, each));
  }

  @Transactional
  public void forget(UUID accountId) {
    lists.forget(accountId);
  }
}
