package com.cymbalvault.pricing.application;

import com.cymbalvault.shared.application.Outbox;
import com.cymbalvault.shared.application.OutboxHandler;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/** Has a price suggested for a cymbal without being asked. Only the owner can approve it. */
@Component
public class AutomaticSuggestion implements OutboxHandler {

  static final String TOPIC = "pricing.suggest";

  private static final Logger log = LoggerFactory.getLogger(AutomaticSuggestion.class);

  private final SuggestionService suggestions;
  private final Outbox outbox;

  AutomaticSuggestion(SuggestionService suggestions, Outbox outbox) {
    this.suggestions = suggestions;
    this.outbox = outbox;
  }

  /** Joins the caller's transaction, so that its purchase and condition are known by then. */
  public void consider(UUID cymbalId) {
    outbox.add(TOPIC, cymbalId);
  }

  @Override
  public String topic() {
    return TOPIC;
  }

  @Override
  public void handle(UUID cymbalId) {
    suggestions.suggestAutomatically(cymbalId);
  }

  @Override
  public void giveUp(UUID cymbalId) {
    log.warn("Gave up suggesting a price for cymbal {}", cymbalId);
  }
}
