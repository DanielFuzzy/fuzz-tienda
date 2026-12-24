package com.cymbalvault.collection.domain;

import java.util.Optional;
import java.util.UUID;

public interface CymbalAssetRepository {

  Optional<CymbalAsset> findById(UUID id);

  boolean existsByModel(UUID modelId);

  void save(CymbalAsset cymbal);

  void add(ConditionAssessment assessment);
}
