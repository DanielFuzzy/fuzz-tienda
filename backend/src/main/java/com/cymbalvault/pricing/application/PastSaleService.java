package com.cymbalvault.pricing.application;

import com.cymbalvault.collection.api.CatalogEntries;
import com.cymbalvault.collection.api.CatalogEntries.ModelDescription;
import com.cymbalvault.collection.api.CymbalDescriptions;
import com.cymbalvault.collection.api.CymbalDirectory;
import com.cymbalvault.collection.api.CymbalDirectory.CymbalReference;
import com.cymbalvault.collection.api.CymbalModels;
import com.cymbalvault.collection.api.CymbalModels.ModelFacts;
import com.cymbalvault.pricing.domain.Market;
import com.cymbalvault.pricing.domain.PastSale;
import com.cymbalvault.pricing.domain.PastSaleRepository;
import com.cymbalvault.sales.api.SalePrices;
import com.cymbalvault.shared.domain.ConflictException;
import com.cymbalvault.shared.domain.NotFoundException;
import com.cymbalvault.shared.domain.RuleViolationException;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Sales from before the vault. The owner approves each one, and they only support prices. */
@Service
@Transactional
public class PastSaleService {

  public record NewPastSale(
      String title,
      String sourceRow,
      Market market,
      LocalDate soldOn,
      BigDecimal price,
      String grade,
      LocalDate boughtOn,
      BigDecimal paid) {}

  /**
   * @param model the name of the model, or null when it is no longer in the catalog
   */
  public record PastSaleView(PastSale sale, String model, String currency) {}

  private final PastSaleRepository sales;
  private final CatalogEntries catalog;
  private final CymbalModels models;
  private final CymbalDirectory cymbals;
  private final CymbalDescriptions descriptions;
  private final SalePrices recorded;
  private final AutomaticSuggestion automatic;
  private final Clock clock;

  PastSaleService(
      PastSaleRepository sales,
      CatalogEntries catalog,
      CymbalModels models,
      CymbalDirectory cymbals,
      CymbalDescriptions descriptions,
      SalePrices recorded,
      AutomaticSuggestion automatic,
      Clock clock) {
    this.sales = sales;
    this.catalog = catalog;
    this.models = models;
    this.cymbals = cymbals;
    this.descriptions = descriptions;
    this.recorded = recorded;
    this.automatic = automatic;
    this.clock = clock;
  }

  /** The model gets an entry in the catalog, so that a cymbal of it finds this sale later. */
  public UUID add(ModelDescription model, NewPastSale data) {
    if (!cymbals.types().contains(model.type())) {
      throw new RuleViolationException("type_unknown", "This type of cymbal does not exist");
    }
    if (data.grade() != null && !descriptions.grades().contains(data.grade())) {
      throw new RuleViolationException("grade_unknown", "This condition does not exist");
    }
    UUID modelId = catalog.findOrCreate(model);
    PastSale sale =
        new PastSale(
            UUID.randomUUID(),
            modelId,
            data.title(),
            data.sourceRow(),
            data.market(),
            data.soldOn(),
            data.price(),
            data.grade(),
            data.boughtOn(),
            data.paid(),
            clock.instant());
    List<CymbalReference> owned = cymbals.ofModel(modelId);
    if (owned.stream().anyMatch(each -> isRecorded(sale, each))) {
      throw new ConflictException(
          "sale_recorded", "This sale is already recorded with its cymbal, so it counts already");
    }
    if (!sales.add(sale)) {
      throw new ConflictException("past_sale_exists", "This row was saved before");
    }
    owned.forEach(each -> automatic.consider(each.id()));
    return sale.id();
  }

  public void remove(UUID id) {
    if (!sales.remove(id, clock.instant())) {
      throw new NotFoundException("past_sale_not_found", "Past sale not found");
    }
  }

  @Transactional(readOnly = true)
  public List<PastSaleView> all() {
    List<PastSale> found = sales.all();
    Map<UUID, ModelFacts> named =
        models.findAll(found.stream().map(PastSale::modelId).distinct().toList());
    return found.stream()
        .map(each -> {
          ModelFacts model = named.get(each.modelId());
          return new PastSaleView(
              each, model == null ? null : model.displayName(), each.market().currency());
        })
        .toList();
  }

  private boolean isRecorded(PastSale sale, CymbalReference cymbal) {
    return recorded.sold(cymbal.id()).stream()
        .anyMatch(each ->
            each.soldOn().equals(sale.soldOn())
                && each.price().currency().equals(sale.market().currency())
                && each.price().amount().compareTo(sale.price()) == 0);
  }
}
