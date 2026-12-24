package com.cymbalvault;

import com.cymbalvault.shared.application.OutboxHandler;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import org.springframework.boot.test.context.TestComponent;

/** Records what the outbox hands over. Part of every test context, so that there is only one. */
@TestComponent
public class OutboxProbe implements OutboxHandler {
  public final List<UUID> handled = new CopyOnWriteArrayList<>();
  public final List<UUID> givenUp = new CopyOnWriteArrayList<>();
  public volatile boolean broken;

  @Override
  public String topic() {
    return "probe";
  }

  @Override
  public void handle(UUID subjectId) {
    handled.add(subjectId);
    if (broken) {
      throw new IllegalStateException("Broken on purpose");
    }
  }

  @Override
  public void giveUp(UUID subjectId) {
    givenUp.add(subjectId);
  }
}
