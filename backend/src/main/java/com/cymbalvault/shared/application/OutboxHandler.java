package com.cymbalvault.shared.application;

import java.util.UUID;

/**
 * Does the work of one outbox topic, outside any transaction. The same entry can arrive more than
 * once, so handling it again must do no harm. An exception means "try again later".
 */
public interface OutboxHandler {

  String topic();

  void handle(UUID subjectId);

  /** Called instead of {@link #handle} once every attempt has failed. */
  void giveUp(UUID subjectId);
}
