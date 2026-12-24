package com.cymbalvault.collection.infrastructure;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface CymbalModelJpaRepository extends JpaRepository<CymbalModelEntity, UUID> {

  Optional<CymbalModelEntity>
      findByManufacturerIdAndProductLineIgnoreCaseAndNameIgnoreCaseAndDiameterInches(
          UUID manufacturerId, String productLine, String name, BigDecimal diameterInches);

  boolean existsByManufacturerId(UUID manufacturerId);
}
