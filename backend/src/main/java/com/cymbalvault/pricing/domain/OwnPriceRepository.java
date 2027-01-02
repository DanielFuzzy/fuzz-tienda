package com.cymbalvault.pricing.domain;

import java.util.List;
import java.util.UUID;

public interface OwnPriceRepository {

  /** In place of an earlier one for the same find. */
  void save(OwnPrice price);

  void remove(UUID id);

  /** The latest first. */
  List<OwnPrice> all();
}
