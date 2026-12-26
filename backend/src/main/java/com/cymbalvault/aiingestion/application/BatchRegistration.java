package com.cymbalvault.aiingestion.application;

import com.cymbalvault.aiingestion.application.BatchViews.RegisteredView;
import com.cymbalvault.shared.domain.DomainException;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Registers the cymbals of a batch one after the other, each in a transaction of its own. If one
 * fails, the others stay registered, and the same request can be sent again.
 */
@Service
public class BatchRegistration {

  private static final Logger log = LoggerFactory.getLogger(BatchRegistration.class);

  private final BatchService batches;

  BatchRegistration(BatchService batches) {
    this.batches = batches;
  }

  public List<RegisteredView> register(UUID batchId, List<UUID> draftIds, Locale language) {
    return draftIds.stream().distinct().map(each -> register(batchId, each, language)).toList();
  }

  private RegisteredView register(UUID batchId, UUID draftId, Locale language) {
    try {
      return new RegisteredView(draftId, batches.register(batchId, draftId, language), null);
    } catch (DomainException exception) {
      return outcome(draftId, exception.getMessage());
    } catch (RuntimeException exception) {
      log.warn("Draft {} of batch {} could not be registered", draftId, batchId, exception);
      return outcome(draftId, "This could not be saved. Try it again");
    }
  }

  /** The same request may have arrived twice at once. Then the other one has done it. */
  private RegisteredView outcome(UUID draftId, String problem) {
    UUID cymbalId = batches.registeredAs(draftId);
    return new RegisteredView(draftId, cymbalId, cymbalId == null ? problem : null);
  }
}
