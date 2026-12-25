package com.cymbalvault.shared.application;

import java.util.UUID;

/**
 * Does the work of one outbox topic, outside any transaction. The same entry can arrive more than
 * once, so handling it again must do no harm. An exception means "try again later".
 */
public interface OutboxHandler {

  String topic();

  /**
   * Whether the work can take minutes. Such work has its own queue, one entry at a time, so that
   * everything else does not have to wait for it.
   */
  default boolean slow() {
    return false;
  }

  void handle(UUID subjectId);

  /** Called instead of {@link #handle} once every attempt has failed. */
  void giveUp(UUID subjectId);
}
