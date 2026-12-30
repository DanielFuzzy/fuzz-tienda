package com.cymbalvault.collection.infrastructure;

import com.cymbalvault.collection.domain.ConditionAssessment;
import com.cymbalvault.collection.domain.CymbalAsset;
import com.cymbalvault.collection.domain.CymbalAssetRepository;
import com.cymbalvault.collection.domain.CymbalDetails;
import com.cymbalvault.collection.domain.CymbalSpecification;
import com.cymbalvault.collection.domain.Defect;
import com.cymbalvault.collection.infrastructure.ConditionAssessmentEntity.DefectEmbeddable;
import jakarta.persistence.EntityManager;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Repository;

@Repository
class JpaCymbalAssetRepository implements CymbalAssetRepository {

  private final CymbalAssetJpaRepository jpa;
  private final EntityManager entityManager;

  JpaCymbalAssetRepository(CymbalAssetJpaRepository jpa, EntityManager entityManager) {
    this.jpa = jpa;
    this.entityManager = entityManager;
  }

  @Override
  public Optional<CymbalAsset> findById(UUID id) {
    return jpa.findById(id).map(JpaCymbalAssetRepository::toDomain);
  }

  @Override
  public boolean existsByModel(UUID modelId) {
    return jpa.existsByModelId(modelId);
  }

  /**
   * Updates go through the managed entity loaded in the same transaction, so its version column
   * rejects concurrent writers at flush.
   */
  @Override
  public void save(CymbalAsset cymbal) {
    CymbalAssetEntity entity =
        cymbal.version() == null
            ? new CymbalAssetEntity()
            : jpa.findById(cymbal.id()).orElseThrow();
    CymbalDetails details = cymbal.details();
    CymbalSpecification specification = details.specification();
    entity.id = cymbal.id();
    entity.modelId = details.modelId();
    entity.nickname = details.nickname();
    entity.serialNumber = details.serialNumber();
    entity.weightGrams = specification.weightGrams();
    entity.weightSource = specification.weightSource();
    entity.productionYear = specification.productionYear();
    entity.finish = specification.finish();
    entity.markings = specification.markings();
    entity.notes = details.notes();
    entity.registeredAt = cymbal.registeredAt();
    entity.archiveReason = cymbal.archiveReason();
    entity.archivedAt = cymbal.archivedAt();
    // Written at once, because other modules read it over JDBC in the same transaction.
    jpa.saveAndFlush(entity);
  }

  @Override
  public void add(ConditionAssessment assessment) {
    ConditionAssessmentEntity entity = new ConditionAssessmentEntity();
    entity.id = assessment.id();
    entity.cymbalId = assessment.cymbalId();
    entity.assessedOn = assessment.assessedOn();
    entity.grade = assessment.grade();
    entity.notes = assessment.notes();
    entity.recordedAt = assessment.recordedAt();
    for (Defect defect : assessment.defects()) {
      DefectEmbeddable embeddable = new DefectEmbeddable();
      embeddable.type = defect.type();
      embeddable.description = defect.description();
      entity.defects.add(embeddable);
    }
    // The cymbal row must exist before the foreign key is checked.
    jpa.flush();
    entityManager.persist(entity);
    // The price of a new cymbal depends on it.
    entityManager.flush();
  }

  private static CymbalAsset toDomain(CymbalAssetEntity entity) {
    return CymbalAsset.reconstitute(
        entity.id,
        new CymbalDetails(
            entity.modelId,
            entity.nickname,
            entity.serialNumber,
            new CymbalSpecification(
                entity.weightGrams,
                entity.weightSource,
                entity.productionYear,
                entity.finish,
                entity.markings),
            entity.notes),
        entity.registeredAt,
        entity.archiveReason,
        entity.archivedAt,
        entity.version);
  }
}
