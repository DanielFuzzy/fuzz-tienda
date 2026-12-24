package com.cymbalvault.collection.infrastructure;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface ManufacturerJpaRepository extends JpaRepository<ManufacturerEntity, UUID> {

  Optional<ManufacturerEntity> findByNameIgnoreCase(String name);
}
