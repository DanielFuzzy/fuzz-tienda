package com.cymbalvault.collection.application;

import com.cymbalvault.collection.api.CymbalWeights;
import com.cymbalvault.collection.application.CollectionQueries.CymbalView;
import com.cymbalvault.collection.application.CollectionQueries.ModelView;
import com.cymbalvault.collection.domain.CymbalTraits;
import com.cymbalvault.collection.domain.CymbalType;
import com.cymbalvault.collection.domain.Thickness;
import com.cymbalvault.collection.domain.WeighedCymbal;
import com.cymbalvault.collection.domain.WeightEstimate;
import com.cymbalvault.collection.domain.WeightEstimator;
import com.cymbalvault.collection.domain.WeightResearch;
import com.cymbalvault.collection.domain.WeightSource;
import com.cymbalvault.shared.domain.NotFoundException;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Works out estimates when somebody asks. Nothing is stored, so none can be out of date. */
@Service
@Transactional(readOnly = true)
public class WeightEstimates implements CymbalWeights {

  /**
   * @param measuredGrams what the scale said, or null. Then the estimate only shows how good the
   *     rules are.
   * @param estimate null when nothing says enough
   */
  public record WeightEstimateView(Integer measuredGrams, Estimate estimate) {}

  private final CollectionQueries queries;

  WeightEstimates(CollectionQueries queries) {
    this.queries = queries;
  }

  /** For a registered cymbal. This never searches the web. */
  public WeightEstimateView of(UUID cymbalId) {
    CymbalView cymbal =
        queries
            .cymbal(cymbalId)
            .orElseThrow(() -> new NotFoundException("cymbal_not_found", "Cymbal not found"));
    ModelView model = cymbal.model();
    // Its own weight would only confirm itself.
    List<WeighedCymbal> others =
        queries.weighed(model.type()).stream().filter(each -> !each.id().equals(cymbalId)).toList();
    var traits =
        new CymbalTraits(
            model.manufacturerName(),
            model.productLine(),
            model.name(),
            model.type(),
            model.diameterInches(),
            model.alloy());
    return new WeightEstimateView(
        cymbal.weightSource() == WeightSource.MEASURED ? cymbal.weightGrams() : null,
        WeightEstimator.estimate(traits, others, WeightResearch.NOTHING)
            .map(WeightEstimates::view)
            .orElse(null));
  }

  @Override
  public Optional<Estimate> estimate(Cymbal cymbal, Research research) {
    CymbalType type = CymbalType.valueOf(cymbal.type());
    return WeightEstimator.estimate(
            new CymbalTraits(
                cymbal.manufacturer(),
                cymbal.productLine(),
                cymbal.name(),
                type,
                cymbal.diameterInches(),
                cymbal.alloy()),
            queries.weighed(type),
            new WeightResearch(
                research.weights().stream()
                    .map(each -> new WeightResearch.PublishedWeight(each.grams(), each.url()))
                    .toList(),
                research.thickness() == null ? null : Thickness.valueOf(research.thickness()),
                research.alloy()))
        .map(WeightEstimates::view);
  }

  private static Estimate view(WeightEstimate estimate) {
    return new Estimate(
        estimate.basis().name(),
        estimate.lowest(),
        estimate.likely(),
        estimate.highest(),
        estimate.marginPercent(),
        estimate.confidence().name(),
        estimate.contradictory(),
        estimate.thickness() == null ? null : estimate.thickness().name(),
        estimate.evidence().stream()
            .map(each ->
                new OwnCymbal(
                    each.id(), each.displayName(), each.traits().diameterInches(), each.grams()))
            .toList(),
        estimate.sources().stream()
            .map(each -> new PublishedWeight(each.grams(), each.url()))
            .toList());
  }
}
