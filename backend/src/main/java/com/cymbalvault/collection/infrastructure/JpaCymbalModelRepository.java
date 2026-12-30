package com.cymbalvault.collection.infrastructure;

import com.cymbalvault.collection.domain.CymbalModel;
import com.cymbalvault.collection.domain.CymbalModelRepository;
import com.cymbalvault.collection.domain.CymbalType;
import com.cymbalvault.collection.domain.Diameter;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Repository;

@Repository
class JpaCymbalModelRepository implements CymbalModelRepository {

  private final CymbalModelJpaRepository jpa;

  JpaCymbalModelRepository(CymbalModelJpaRepository jpa) {
    this.jpa = jpa;
  }

  @Override
  public Optional<CymbalModel> findById(UUID id) {
    return jpa.findById(id).map(JpaCymbalModelRepository::toDomain);
  }

  @Override
  public Optional<CymbalModel> findEquivalent(CymbalModel model) {
    return jpa.findByManufacturerIdAndProductLineIgnoreCaseAndNameIgnoreCaseAndDiameterInches(
            model.manufacturerId(), model.productLine(), model.name(), model.diameter().inches())
        .map(JpaCymbalModelRepository::toDomain);
  }

  @Override
  public List<CymbalModel> findByType(CymbalType type, BigDecimal smallest, BigDecimal largest) {
    return jpa.findByTypeAndDiameterInchesBetweenOrderById(type, smallest, largest).stream()
        .map(JpaCymbalModelRepository::toDomain)
        .toList();
  }

  @Override
  public boolean existsByManufacturer(UUID manufacturerId) {
    return jpa.existsByManufacturerId(manufacturerId);
  }

  @Override
  public void save(CymbalModel model) {
    CymbalModelEntity entity = jpa.findById(model.id()).orElseGet(CymbalModelEntity::new);
    entity.id = model.id();
    entity.manufacturerId = model.manufacturerId();
    entity.productLine = model.productLine();
    entity.name = model.name();
    entity.type = model.type();
    entity.diameterInches = model.diameter().inches();
    entity.alloy = model.alloy();
    // Other modules read it with plain SQL in the same transaction.
    jpa.saveAndFlush(entity);
  }

  @Override
  public void delete(UUID id) {
    jpa.deleteById(id);
  }

  private static CymbalModel toDomain(CymbalModelEntity entity) {
    return new CymbalModel(
        entity.id,
        entity.manufacturerId,
        entity.productLine,
        entity.name,
        entity.type,
        new Diameter(entity.diameterInches),
        entity.alloy);
  }
}
