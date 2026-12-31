package com.cymbalvault.orders.application;

import java.util.List;
import java.util.UUID;

/** Some cymbals of the cart can't be bought now. Nothing is left out silently: these are named. */
public final class CheckoutRefusedException extends RuntimeException {

  public enum Reason {
    /** Not on show, sold, not for sale, or somebody else is paying for it. */
    NOT_AVAILABLE,
    NO_PRICE
  }

  /**
   * @param name null for one that is no longer on show
   */
  public record Item(UUID cymbalId, String name, Reason reason) {}

  private final List<Item> items;

  public CheckoutRefusedException(List<Item> items) {
    super("Some cymbals in the cart can't be bought right now. Remove them to go on");
    this.items = List.copyOf(items);
  }

  public List<Item> items() {
    return items;
  }
}
