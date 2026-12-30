package com.cymbalvault.pricing.application;

import com.cymbalvault.collection.api.CatalogEntries;
import com.cymbalvault.collection.api.CatalogEntries.ModelDescription;
import com.cymbalvault.collection.api.CatalogEntries.RelatedModel;
import com.cymbalvault.collection.api.CymbalDescriptions;
import com.cymbalvault.collection.api.CymbalDescriptions.Condition;
import com.cymbalvault.collection.api.CymbalDirectory;
import com.cymbalvault.collection.api.CymbalDirectory.CymbalReference;
import com.cymbalvault.pricing.domain.Evidence;
import com.cymbalvault.pricing.domain.Evidence.Source;
import com.cymbalvault.pricing.domain.Evidence.Use;
import com.cymbalvault.pricing.domain.Market;
import com.cymbalvault.pricing.domain.MarketPrice.Origin;
import com.cymbalvault.pricing.domain.ModelIdentity;
import com.cymbalvault.pricing.domain.PastSale;
import com.cymbalvault.pricing.domain.PastSaleRepository;
import com.cymbalvault.pricing.domain.PriceKind;
import com.cymbalvault.pricing.domain.PriceMethod;
import com.cymbalvault.pricing.domain.PriceSuggestion;
import com.cymbalvault.pricing.domain.PriceSuggestion.Inputs;
import com.cymbalvault.pricing.domain.SuggestionRepository;
import com.cymbalvault.sales.api.SalePrices;
import com.cymbalvault.valuation.api.ListingEvidence;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/** Everything the vault knows about prices of a model, whether or not the catalog has it. */
@Component
class MarketEvidence {

  private final SuggestionRepository suggestions;
  private final PastSaleRepository pastSales;
  private final CatalogEntries catalog;
  private final CymbalDirectory cymbals;
  private final CymbalDescriptions descriptions;
  private final SalePrices sales;
  private final ListingEvidence valuations;

  MarketEvidence(
      SuggestionRepository suggestions,
      PastSaleRepository pastSales,
      CatalogEntries catalog,
      CymbalDirectory cymbals,
      CymbalDescriptions descriptions,
      SalePrices sales,
      ListingEvidence valuations) {
    this.suggestions = suggestions;
    this.pastSales = pastSales;
    this.catalog = catalog;
    this.cymbals = cymbals;
    this.descriptions = descriptions;
    this.sales = sales;
    this.valuations = valuations;
  }

  /** The cymbals of the model, with archived ones. */
  List<CymbalReference> owned(ModelIdentity model) {
    return modelOf(model).map(cymbals::ofModel).orElse(List.of());
  }

  /** How many of these are offered to buyers now. */
  int forSale(List<CymbalReference> owned) {
    return (int) owned.stream().filter(each -> sales.offer(each.id()).isPresent()).count();
  }

  /**
   * What the rules make of it. The owner's sales of related models only join when nothing else
   * gives a price.
   *
   * @param cymbalId the cymbal, or its draft
   */
  PriceSuggestion suggest(
      UUID cymbalId, ModelIdentity model, Market market, Inputs inputs, Instant now) {
    PriceMethod method = new PriceMethod(descriptions.grades());
    List<Evidence> found = of(model, market);
    PriceSuggestion suggestion = method.suggest(cymbalId, market, found, inputs, now);
    if (suggestion.hasPrice()) {
      return suggestion;
    }
    List<Evidence> all = new ArrayList<>(found);
    all.addAll(relatedSales(model, market));
    return method.suggest(cymbalId, market, all, inputs, now);
  }

  /** Of the same maker if there are any, and otherwise of all makers. */
  private List<Evidence> relatedSales(ModelIdentity model, Market market) {
    Map<Boolean, List<Evidence>> bySameMaker =
        catalog.related(described(model)).stream()
            .collect(
                Collectors.partitioningBy(
                    RelatedModel::sameMaker,
                    Collectors.flatMapping(
                        each ->
                            sales(
                                each.id(), cymbals.ofModel(each.id()), market, Source.RELATED_SALE)
                                .stream(),
                        Collectors.toList())));
    return bySameMaker.get(bySameMaker.get(true).isEmpty() ? false : true);
  }

  private Optional<UUID> modelOf(ModelIdentity model) {
    return catalog.find(described(model));
  }

  private static ModelDescription described(ModelIdentity model) {
    return new ModelDescription(
        model.manufacturer(),
        model.productLine(),
        model.name(),
        model.type(),
        model.diameterInches(),
        null);
  }

  /** Only prices in the currency of the market. None is ever converted. */
  private List<Evidence> of(ModelIdentity model, Market market) {
    UUID modelId = modelOf(model).orElse(null);
    List<CymbalReference> sameModel = modelId == null ? List.of() : cymbals.ofModel(modelId);
    List<UUID> ids = sameModel.stream().map(CymbalReference::id).toList();
    List<Evidence> found = new ArrayList<>();
    found.addAll(sales(modelId, sameModel, market, Source.OWN_SALE));
    suggestions.pricesFor(ids, model.key()).stream()
        .filter(each -> each.market() == market)
        .map(each ->
            new Evidence(
                source(each.origin()),
                each.kind(),
                each.title(),
                each.url(),
                each.price(),
                each.grade(),
                each.seenOn(),
                each.offered(),
                each.place(),
                Use.COUNTED))
        .forEach(found::add);
    valuations.listingsFor(ids).stream()
        .filter(each ->
            each.price().currency().equals(market.currency()) && each.price().amount().signum() > 0)
        .map(each ->
            new Evidence(
                Source.VALUATION,
                each.sold() ? PriceKind.SOLD : PriceKind.ASKED,
                each.title(),
                each.url(),
                each.price().amount(),
                null,
                each.seenOn(),
                Use.COUNTED))
        .forEach(found::add);
    return found;
  }

  /**
   * What the owner sold, in the vault and before it.
   *
   * @param modelId null when the catalog doesn't know the model
   */
  private List<Evidence> sales(
      UUID modelId, List<CymbalReference> owned, Market market, Source source) {
    List<Evidence> found = new ArrayList<>();
    for (CymbalReference each : owned) {
      String grade = descriptions.condition(each.id()).map(Condition::grade).orElse(null);
      sales.sold(each.id()).stream()
          .filter(sold -> sold.price().currency().equals(market.currency()))
          .map(sold ->
              new Evidence(
                  source,
                  PriceKind.SOLD,
                  each.displayName(),
                  null,
                  sold.price().amount(),
                  grade,
                  sold.soldOn(),
                  Use.COUNTED))
          .forEach(found::add);
    }
    (modelId == null ? List.<PastSale>of() : pastSales.ofModel(modelId))
        .stream()
            .filter(each -> each.market() == market)
            .map(each ->
                new Evidence(
                    source,
                    PriceKind.SOLD,
                    each.title(),
                    null,
                    each.price(),
                    each.grade(),
                    each.soldOn(),
                    Use.COUNTED))
            .forEach(found::add);
    return found;
  }

  private static Source source(Origin origin) {
    return switch (origin) {
      case ENTERED -> Source.ENTERED;
      case WEB -> Source.WEB;
      case WEB_SIMILAR -> Source.WEB_SIMILAR;
    };
  }
}
