package com.cymbalvault.collection.application;

import com.cymbalvault.collection.api.CatalogEntries;
import com.cymbalvault.collection.domain.CymbalAssetRepository;
import com.cymbalvault.collection.domain.CymbalModel;
import com.cymbalvault.collection.domain.CymbalModelRepository;
import com.cymbalvault.collection.domain.CymbalType;
import com.cymbalvault.collection.domain.Diameter;
import com.cymbalvault.collection.domain.Manufacturer;
import com.cymbalvault.collection.domain.ManufacturerRepository;
import com.cymbalvault.shared.domain.ConflictException;
import com.cymbalvault.shared.domain.NotFoundException;
import com.cymbalvault.shared.domain.Text;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Maintains the reusable reference catalog: manufacturers and cymbal models. */
@Service
@Transactional
public class CatalogService implements CatalogEntries {

  public record ManufacturerData(String name, String country) {}

  public record ModelData(
      UUID manufacturerId,
      String productLine,
      String name,
      CymbalType type,
      BigDecimal diameterInches,
      String alloy) {}

  private final ManufacturerRepository manufacturers;
  private final CymbalModelRepository models;
  private final CymbalAssetRepository cymbals;

  CatalogService(
      ManufacturerRepository manufacturers,
      CymbalModelRepository models,
      CymbalAssetRepository cymbals) {
    this.manufacturers = manufacturers;
    this.models = models;
    this.cymbals = cymbals;
  }

  public UUID createManufacturer(ManufacturerData data) {
    return saveManufacturer(UUID.randomUUID(), data);
  }

  public void updateManufacturer(UUID id, ManufacturerData data) {
    requireManufacturer(id);
    saveManufacturer(id, data);
  }

  public void deleteManufacturer(UUID id) {
    requireManufacturer(id);
    if (models.existsByManufacturer(id)) {
      throw new ConflictException(
          "manufacturer_in_use", "This manufacturer still has models in the catalog");
    }
    manufacturers.delete(id);
  }

  public UUID createModel(ModelData data) {
    return saveModel(UUID.randomUUID(), data);
  }

  public void updateModel(UUID id, ModelData data) {
    requireModel(id);
    saveModel(id, data);
  }

  public void deleteModel(UUID id) {
    requireModel(id);
    if (cymbals.existsByModel(id)) {
      throw new ConflictException("model_in_use", "Cymbals are registered with this model");
    }
    models.delete(id);
  }

  @Override
  public UUID findOrCreate(ModelDescription model) {
    UUID maker =
        makerOf(model)
            .orElseGet(() -> createManufacturer(new ManufacturerData(model.manufacturer(), null)));
    CymbalModel wanted = modelOf(maker, model);
    return models
        .findEquivalent(wanted)
        .map(CymbalModel::id)
        .orElseGet(() -> {
          models.save(wanted);
          return wanted.id();
        });
  }

  @Override
  @Transactional(readOnly = true)
  public Optional<UUID> find(ModelDescription model) {
    return makerOf(model)
        .flatMap(maker -> models.findEquivalent(modelOf(maker, model)))
        .map(CymbalModel::id);
  }

  @Override
  @Transactional(readOnly = true)
  public List<RelatedModel> related(ModelDescription model) {
    UUID maker = makerOf(model).orElse(null);
    UUID itself = find(model).orElse(null);
    return models
        .findByType(
            CymbalType.valueOf(model.type()),
            model.diameterInches().subtract(BigDecimal.ONE),
            model.diameterInches().add(BigDecimal.ONE))
        .stream()
        .filter(each -> !each.id().equals(itself))
        .map(each -> new RelatedModel(each.id(), each.manufacturerId().equals(maker)))
        .toList();
  }

  private Optional<UUID> makerOf(ModelDescription model) {
    return manufacturers
        .findByName(Text.required(model.manufacturer(), "Manufacturer", 120))
        .map(Manufacturer::id);
  }

  private static CymbalModel modelOf(UUID maker, ModelDescription model) {
    return new CymbalModel(
        UUID.randomUUID(),
        maker,
        model.productLine(),
        model.name(),
        CymbalType.valueOf(model.type()),
        new Diameter(model.diameterInches()),
        model.alloy());
  }

  private UUID saveManufacturer(UUID id, ManufacturerData data) {
    Manufacturer manufacturer = new Manufacturer(id, data.name(), data.country());
    manufacturers
        .findByName(manufacturer.name())
        .filter(existing -> !existing.id().equals(id))
        .ifPresent(existing -> {
          throw new ConflictException(
              "manufacturer_exists", existing.name() + " is already in the catalog");
        });
    manufacturers.save(manufacturer);
    return id;
  }

  private UUID saveModel(UUID id, ModelData data) {
    CymbalModel model =
        new CymbalModel(
            id,
            data.manufacturerId(),
            data.productLine(),
            data.name(),
            data.type(),
            new Diameter(data.diameterInches()),
            data.alloy());
    requireManufacturer(model.manufacturerId());
    models
        .findEquivalent(model)
        .filter(existing -> !existing.id().equals(id))
        .ifPresent(existing -> {
          throw new ConflictException(
              "model_exists", "This model is already in the catalog at that diameter");
        });
    models.save(model);
    return id;
  }

  private void requireManufacturer(UUID id) {
    if (manufacturers.findById(id).isEmpty()) {
      throw new NotFoundException("manufacturer_not_found", "Manufacturer not found");
    }
  }

  private void requireModel(UUID id) {
    if (models.findById(id).isEmpty()) {
      throw new NotFoundException("model_not_found", "Cymbal model not found");
    }
  }
}
