package com.cymbalvault.collection.application;

import com.cymbalvault.collection.application.CollectionQueries.CymbalView;
import com.cymbalvault.collection.domain.CymbalModel;
import com.cymbalvault.collection.domain.Diameter;
import com.cymbalvault.collection.domain.WeighedCymbal;
import com.cymbalvault.collection.domain.WeightEstimate;
import com.cymbalvault.collection.domain.WeightEstimator;
import com.cymbalvault.collection.domain.WeightSource;
import com.cymbalvault.shared.domain.NotFoundException;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Works out estimates when somebody looks. Nothing is stored, so none can be out of date. */
@Service
@Transactional(readOnly = true)
public class WeightEstimates {

  /**
   * @param measuredGrams what the scale said, or null. Then the estimate only shows how good the
   *     rules are.
   * @param estimate null when too little was weighed
   */
  public record WeightEstimateView(Integer measuredGrams, WeightEstimate estimate) {}

  private final CollectionQueries queries;

  WeightEstimates(CollectionQueries queries) {
    this.queries = queries;
  }

  public WeightEstimateView of(UUID cymbalId) {
    CymbalView cymbal =
        queries
            .cymbal(cymbalId)
            .orElseThrow(() -> new NotFoundException("cymbal_not_found", "Cymbal not found"));
    var model =
        new CymbalModel(
            cymbal.model().id(),
            cymbal.model().manufacturerId(),
            cymbal.model().productLine(),
            cymbal.model().name(),
            cymbal.model().type(),
            new Diameter(cymbal.model().diameterInches()),
            cymbal.model().alloy());
    // Its own weight would only confirm itself.
    List<WeighedCymbal> others =
        queries.weighed(model.type()).stream().filter(each -> !each.id().equals(cymbalId)).toList();
    return new WeightEstimateView(
        cymbal.weightSource() == WeightSource.MEASURED ? cymbal.weightGrams() : null,
        WeightEstimator.estimate(model, others).orElse(null));
  }
}
