package com.cymbalvault.acquisition.domain;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Deliveries of removed acquisitions are never returned. */
public interface DeliveryRepository {

  /** Adds or replaces it. */
  void save(Delivery delivery);

  void remove(UUID acquisitionId);

  Optional<Delivery> find(UUID acquisitionId);

  List<Delivery> findAll();
}
