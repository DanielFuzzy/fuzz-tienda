package com.cymbalvault.orders.domain;

import com.cymbalvault.shared.domain.Money;
import java.util.UUID;

/**
 * One cymbal as it was offered when the order was made. Later changes of the catalog or the price
 * don't reach it. There is never more than one of it.
 *
 * @param photoId its picture in the shop, or null
 */
public record OrderLine(UUID cymbalId, String name, Money price, UUID photoId) {}
