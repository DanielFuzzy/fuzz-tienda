package com.cymbalvault.collection.infrastructure;

import com.cymbalvault.collection.domain.CymbalType;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface CymbalModelJpaRepository extends JpaRepository<CymbalModelEntity, UUID> {

  Optional<CymbalModelEntity>
      findByManufacturerIdAndProductLineIgnoreCaseAndNameIgnoreCaseAndDiameterInches(
          UUID manufacturerId, String productLine, String name, BigDecimal diameterInches);

  List<CymbalModelEntity> findByTypeAndDiameterInchesBetweenOrderById(
      CymbalType type, BigDecimal smallest, BigDecimal largest);

  boolean existsByManufacturerId(UUID manufacturerId);
}
