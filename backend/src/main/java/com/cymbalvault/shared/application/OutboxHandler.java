package com.cymbalvault.shared.application;

import java.util.UUID;

/**
 * Does the work of one outbox topic, outside any transaction. The same entry can arrive more than
 * once, so handling it again must do no harm. An exception means "try again later".
 */
public interface OutboxHandler {

  String topic();

  /** Work of one queue never waits for work of another. */
  enum Queue {
    QUICK,
    /** Takes long and needs much of this computer, so there is one at a time. */
    HEAVY,
    /** Mostly waits for somebody else, so several can wait at once. */
    WAITING,
    /** The same, but for some minutes, so that it never keeps a scan waiting. */
    RESEARCH
  }

  default Queue queue() {
    return Queue.QUICK;
  }

  void handle(UUID subjectId);

  /** Called instead of {@link #handle} once every attempt has failed. */
  void giveUp(UUID subjectId);
}
