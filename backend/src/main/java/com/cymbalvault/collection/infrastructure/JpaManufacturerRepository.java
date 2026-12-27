package com.cymbalvault.collection.infrastructure;

import com.cymbalvault.collection.domain.Manufacturer;
import com.cymbalvault.collection.domain.ManufacturerRepository;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Repository;

@Repository
class JpaManufacturerRepository implements ManufacturerRepository {

  private final ManufacturerJpaRepository jpa;

  JpaManufacturerRepository(ManufacturerJpaRepository jpa) {
    this.jpa = jpa;
  }

  @Override
  public Optional<Manufacturer> findById(UUID id) {
    return jpa.findById(id).map(JpaManufacturerRepository::toDomain);
  }

  @Override
  public Optional<Manufacturer> findByName(String name) {
    return jpa.findByNameIgnoreCase(name).map(JpaManufacturerRepository::toDomain);
  }

  @Override
  public void save(Manufacturer manufacturer) {
    ManufacturerEntity entity = jpa.findById(manufacturer.id()).orElseGet(ManufacturerEntity::new);
    entity.id = manufacturer.id();
    entity.name = manufacturer.name();
    entity.country = manufacturer.country();
    // Other modules read it with plain SQL in the same transaction.
    jpa.saveAndFlush(entity);
  }

  @Override
  public void delete(UUID id) {
    jpa.deleteById(id);
  }

  private static Manufacturer toDomain(ManufacturerEntity entity) {
    return new Manufacturer(entity.id, entity.name, entity.country);
  }
}
