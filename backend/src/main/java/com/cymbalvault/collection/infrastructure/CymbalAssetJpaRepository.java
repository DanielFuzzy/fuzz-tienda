package com.cymbalvault.collection.infrastructure;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface CymbalAssetJpaRepository extends JpaRepository<CymbalAssetEntity, UUID> {

  boolean existsByModelId(UUID modelId);
}
