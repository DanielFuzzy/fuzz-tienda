package com.cymbalvault.aiingestion.application;

import com.cymbalvault.aiingestion.application.CymbalAnalyst.StatedThickness;
import com.cymbalvault.aiingestion.application.CymbalAnalyst.WeightFindings;
import com.cymbalvault.aiingestion.domain.ProposedField;
import com.cymbalvault.collection.api.CymbalWeights;
import com.cymbalvault.collection.api.CymbalWeights.Cymbal;
import com.cymbalvault.collection.api.CymbalWeights.Estimate;
import com.cymbalvault.collection.api.CymbalWeights.PublishedWeight;
import com.cymbalvault.collection.api.CymbalWeights.Research;
import com.cymbalvault.shared.domain.RuleViolationException;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.function.Function;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Finds the best weight for a cymbal that is about to be registered. It holds no database
 * connection while it searches, because that takes a while.
 */
@Service
public class WeightSearch {

  /**
   * @param searched false when the web could not be asked, so that a later try may know more
   */
  public record WeightSuggestion(boolean searched, Estimate estimate) {}

  private record Answer(Instant at, FutureTask<WeightFindings> task) {}

  private static final Logger log = LoggerFactory.getLogger(WeightSearch.class);

  /** Several cymbals of a model, and a form that is opened again, need one search. */
  private static final Duration REMEMBERED = Duration.ofDays(1);

  private static final int MOST_REMEMBERED = 500;

  private final CymbalAnalyst analyst;
  private final CymbalWeights weights;
  private final Clock clock;
  private final Map<String, Answer> answers = new ConcurrentHashMap<>();

  WeightSearch(CymbalAnalyst analyst, CymbalWeights weights, Clock clock) {
    this.analyst = analyst;
    this.weights = weights;
    this.clock = clock;
  }

  /**
   * @param values by field. Only the alloy may be missing.
   */
  public WeightSuggestion suggest(Function<ProposedField, String> values) {
    Cymbal cymbal =
        cymbal(values)
            .orElseThrow(() ->
                new RuleViolationException(
                    "value_invalid", "One of the values you typed is not possible"));
    Optional<Estimate> own = weights.estimate(cymbal, Research.NOTHING);
    if (own.filter(Estimate::settled).isPresent()) {
      return new WeightSuggestion(true, own.get());
    }
    Optional<Research> found = search(cymbal);
    return new WeightSuggestion(
        found.isPresent(),
        found.map(research -> weights.estimate(cymbal, research)).orElse(own).orElse(null));
  }

  /** Searches ahead, so that the owner needn't wait. Does nothing for an unnamed cymbal. */
  void prepare(Function<ProposedField, String> values) {
    if (cymbal(values).isPresent()) {
      Thread.startVirtualThread(() -> {
        try {
          suggest(values);
        } catch (RuntimeException exception) {
          log.warn("A weight could not be prepared: {}", exception.toString());
        }
      });
    }
  }

  private static Optional<Cymbal> cymbal(Function<ProposedField, String> values) {
    Function<ProposedField, String> usual =
        field -> field.normalize(values.apply(field)).orElse(null);
    var cymbal =
        new Cymbal(
            usual.apply(ProposedField.MANUFACTURER),
            usual.apply(ProposedField.PRODUCT_LINE),
            usual.apply(ProposedField.MODEL_NAME),
            usual.apply(ProposedField.TYPE),
            Optional.ofNullable(usual.apply(ProposedField.DIAMETER_INCHES))
                .map(BigDecimal::new)
                .orElse(null),
            usual.apply(ProposedField.ALLOY));
    boolean named =
        cymbal.manufacturer() != null
            && cymbal.productLine() != null
            && cymbal.name() != null
            && cymbal.type() != null
            && cymbal.diameterInches() != null;
    return named ? Optional.of(cymbal) : Optional.empty();
  }

  /** Empty when the search was not possible. The estimate then goes without it. */
  private Optional<Research> search(Cymbal cymbal) {
    if (!analyst.available()) {
      return Optional.empty();
    }
    String model =
        "%s %s %s, %s inches, %s"
            .formatted(
                cymbal.manufacturer(),
                cymbal.productLine(),
                cymbal.name(),
                cymbal.diameterInches().stripTrailingZeros().toPlainString(),
                cymbal.type().toLowerCase(Locale.ROOT).replace('_', ' '));
    if (answers.size() >= MOST_REMEMBERED) {
      answers.clear();
    }
    String key = model.toLowerCase(Locale.ROOT);
    Instant now = clock.instant();
    Answer answer =
        answers.compute(
            key,
            (_, known) ->
                known != null && known.at().plus(REMEMBERED).isAfter(now)
                    ? known
                    : new Answer(now, new FutureTask<>(() -> analyst.searchWeight(model))));
    // Runs once. Whoever comes later waits for the same answer.
    answer.task().run();
    try {
      return Optional.of(research(answer.task().get()));
    } catch (ExecutionException exception) {
      answers.remove(key, answer);
      log.warn("The weight could not be searched: {}", exception.getCause().toString());
      return Optional.empty();
    } catch (InterruptedException _) {
      Thread.currentThread().interrupt();
      return Optional.empty();
    }
  }

  private static Research research(WeightFindings found) {
    return new Research(
        found.weights().stream()
            .map(each -> new PublishedWeight(each.grams(), each.url()))
            .toList(),
        found.thickness() == null || found.thickness() == StatedThickness.UNKNOWN
            ? null
            : found.thickness().name(),
        found.alloy() == null || found.alloy().isBlank() ? null : found.alloy());
  }
}
