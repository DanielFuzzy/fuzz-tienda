package com.cymbalvault.showroom.application;

import com.cymbalvault.shared.domain.Money;
import com.cymbalvault.showroom.api.ShopItems;
import com.cymbalvault.showroom.application.ShowroomViews.Availability;
import com.cymbalvault.showroom.application.ShowroomViews.Exhibit;
import java.util.Collection;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.stereotype.Service;

/** Asks the shop window itself, so that nothing is sold in another way than it is shown. */
@Service
class ShopItemService implements ShopItems {

  private final ShowroomService showroom;

  ShopItemService(ShowroomService showroom) {
    this.showroom = showroom;
  }

  @Override
  public Map<UUID, Item> find(Collection<UUID> cymbalIds) {
    return showroom.exhibits().stream()
        .filter(each -> cymbalIds.contains(each.id()))
        .map(ShopItemService::item)
        .collect(Collectors.toMap(Item::cymbalId, Function.identity()));
  }

  private static Item item(Exhibit exhibit) {
    return new Item(
        exhibit.id(),
        name(exhibit),
        exhibit.availability() == Availability.AVAILABLE_FOR_PURCHASE,
        exhibit.price() == null
            ? null
            : new Money(exhibit.price().amount(), exhibit.price().currency()),
        exhibit.photo());
  }

  /** Such as: Zildjian K Custom Dark Crash 18″. */
  private static String name(Exhibit exhibit) {
    return Stream.of(
            exhibit.manufacturer(),
            exhibit.productLine(),
            exhibit.model(),
            exhibit.diameterInches().stripTrailingZeros().toPlainString() + "″")
        .filter(each -> each != null && !each.isBlank())
        .collect(Collectors.joining(" "));
  }
}
