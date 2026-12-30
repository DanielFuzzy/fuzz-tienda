package com.cymbalvault.collection.application;

import com.cymbalvault.collection.api.CymbalRegistration;
import com.cymbalvault.collection.api.SellingPrices;
import com.cymbalvault.collection.domain.ArchiveReason;
import com.cymbalvault.collection.domain.ConditionGrade;
import com.cymbalvault.collection.domain.CymbalAsset;
import com.cymbalvault.collection.domain.CymbalAssetRepository;
import com.cymbalvault.collection.domain.CymbalDetails;
import com.cymbalvault.collection.domain.CymbalModelRepository;
import com.cymbalvault.collection.domain.CymbalSpecification;
import com.cymbalvault.collection.domain.Defect;
import com.cymbalvault.collection.domain.DefectType;
import com.cymbalvault.collection.domain.WeightSource;
import com.cymbalvault.shared.application.DomainEventPublisher;
import com.cymbalvault.shared.domain.Choice;
import com.cymbalvault.shared.domain.NotFoundException;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Commands on physical cymbals. */
@Service
@Transactional
public class CymbalService implements CymbalRegistration {

  public record AssessmentData(
      LocalDate assessedOn, ConditionGrade grade, List<Defect> defects, String notes) {}

  private final CymbalAssetRepository cymbals;
  private final CymbalModelRepository models;
  private final SellingPrices prices;
  private final DomainEventPublisher events;
  private final Clock clock;

  CymbalService(
      CymbalAssetRepository cymbals,
      CymbalModelRepository models,
      SellingPrices prices,
      DomainEventPublisher events,
      Clock clock) {
    this.cymbals = cymbals;
    this.models = models;
    this.prices = prices;
    this.events = events;
    this.clock = clock;
  }

  /**
   * Registers a cymbal, optionally with its first condition assessment, as one unit.
   *
   * @param pesos what the owner wants to ask for it, in Mexican pesos
   */
  public UUID register(CymbalDetails details, AssessmentData initialAssessment, BigDecimal pesos) {
    return register(details, initialAssessment, cymbal -> prices.approve(cymbal, pesos));
  }

  private UUID register(
      CymbalDetails details, AssessmentData initialAssessment, Consumer<UUID> pricing) {
    requireModel(details.modelId());
    CymbalAsset cymbal = CymbalAsset.register(details, clock.instant());
    cymbals.save(cymbal);
    if (initialAssessment != null) {
      addAssessment(cymbal, initialAssessment);
    }
    pricing.accept(cymbal.id());
    events.publishEventsOf(cymbal);
    return cymbal.id();
  }

  @Override
  public UUID register(NewCymbal cymbal, UUID draftId) {
    FirstAssessment first = cymbal.assessment();
    return register(
        new CymbalDetails(
            cymbal.modelId(),
            cymbal.nickname(),
            cymbal.serialNumber(),
            new CymbalSpecification(
                cymbal.weightGrams(),
                cymbal.weightSource() == null
                    ? null
                    : Choice.of(WeightSource.class, cymbal.weightSource(), "Weight source"),
                cymbal.productionYear(),
                cymbal.finish(),
                cymbal.markings()),
            cymbal.notes()),
        first == null
            ? null
            : new AssessmentData(
                first.assessedOn(),
                Choice.of(ConditionGrade.class, first.grade(), "Condition"),
                first.damage().stream()
                    .map(damage ->
                        new Defect(
                            Choice.of(DefectType.class, damage.type(), "Damage"),
                            damage.description()))
                    .toList(),
                first.notes()),
        id -> prices.adopt(draftId, id));
  }

  public void updateDetails(UUID id, long expectedVersion, CymbalDetails details) {
    change(
        id,
        cymbal -> {
          cymbal.requireVersion(expectedVersion);
          requireModel(details.modelId());
          cymbal.updateDetails(details, clock.instant());
        });
  }

  /** For when the cymbal is on the scale, without touching anything else. */
  public void recordWeight(UUID id, Integer grams, WeightSource source) {
    change(id, cymbal -> cymbal.recordWeight(grams, source, clock.instant()));
  }

  /** What the owner accepts of an estimate, changed or not. */
  public void adoptEstimatedWeight(UUID id, int grams) {
    change(id, cymbal -> cymbal.adoptEstimatedWeight(grams, clock.instant()));
  }

  public void archive(UUID id, ArchiveReason reason) {
    change(id, cymbal -> cymbal.archive(reason, clock.instant()));
  }

  public void restore(UUID id) {
    change(id, cymbal -> cymbal.restore(clock.instant()));
  }

  public UUID assessCondition(UUID id, AssessmentData data) {
    CymbalAsset cymbal = load(id);
    UUID assessmentId = addAssessment(cymbal, data);
    events.publishEventsOf(cymbal);
    return assessmentId;
  }

  private UUID addAssessment(CymbalAsset cymbal, AssessmentData data) {
    var assessment =
        cymbal.assessCondition(
            data.assessedOn(), data.grade(), data.defects(), data.notes(), clock.instant());
    cymbals.add(assessment);
    return assessment.id();
  }

  private void change(UUID id, Consumer<CymbalAsset> action) {
    CymbalAsset cymbal = load(id);
    action.accept(cymbal);
    cymbals.save(cymbal);
    events.publishEventsOf(cymbal);
  }

  private CymbalAsset load(UUID id) {
    return cymbals
        .findById(id)
        .orElseThrow(() -> new NotFoundException("cymbal_not_found", "Cymbal not found"));
  }

  private void requireModel(UUID modelId) {
    if (models.findById(modelId).isEmpty()) {
      throw new NotFoundException("model_not_found", "Cymbal model not found");
    }
  }
}
