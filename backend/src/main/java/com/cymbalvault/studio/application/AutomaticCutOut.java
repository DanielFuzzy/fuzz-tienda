package com.cymbalvault.studio.application;

import com.cymbalvault.shared.application.Outbox;
import com.cymbalvault.shared.application.OutboxHandler;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/** Has the main photo of a cymbal cut out without being asked, so that the cases can show it. */
@Component
public class AutomaticCutOut implements OutboxHandler {

  static final String TOPIC = "studio.automatic";

  private static final Logger log = LoggerFactory.getLogger(AutomaticCutOut.class);

  private final StudioService studio;
  private final Outbox outbox;

  AutomaticCutOut(StudioService studio, Outbox outbox) {
    this.studio = studio;
    this.outbox = outbox;
  }

  /** Joins the caller's transaction. Asking again for the same photo does nothing. */
  public void consider(UUID cymbalId) {
    outbox.add(TOPIC, cymbalId);
  }

  @Override
  public String topic() {
    return TOPIC;
  }

  /** Behind what the owner has asked for. */
  @Override
  public Queue queue() {
    return Queue.HEAVY;
  }

  @Override
  public void handle(UUID cymbalId) {
    studio.startAutomatically(cymbalId);
  }

  @Override
  public void giveUp(UUID cymbalId) {
    log.warn("Gave up cutting out the main photo of cymbal {}", cymbalId);
  }
}
