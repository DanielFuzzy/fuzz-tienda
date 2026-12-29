package com.cymbalvault.aiingestion.presentation;

import com.cymbalvault.aiingestion.application.WeightSearch;
import com.cymbalvault.aiingestion.application.WeightSearch.WeightSuggestion;
import com.cymbalvault.aiingestion.domain.ProposedField;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import java.util.HashMap;
import java.util.Map;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
class WeightSuggestionController {

  record ModelRequest(
      @NotBlank String manufacturer,
      @NotBlank String productLine,
      @NotBlank String name,
      @NotBlank String type,
      @NotBlank String diameterInches,
      String alloy) {}

  private final WeightSearch weights;

  WeightSuggestionController(WeightSearch weights) {
    this.weights = weights;
  }

  /** It stores nothing. A POST, because it can start a search that costs money. */
  @PostMapping("/api/weight-suggestions")
  WeightSuggestion suggest(@Valid @RequestBody ModelRequest model) {
    Map<ProposedField, String> values = new HashMap<>();
    values.put(ProposedField.MANUFACTURER, model.manufacturer());
    values.put(ProposedField.PRODUCT_LINE, model.productLine());
    values.put(ProposedField.MODEL_NAME, model.name());
    values.put(ProposedField.TYPE, model.type());
    values.put(ProposedField.DIAMETER_INCHES, model.diameterInches());
    values.put(ProposedField.ALLOY, model.alloy());
    return weights.suggest(values::get);
  }
}
