package com.cymbalvault.shared.application;

import java.util.UUID;

/**
 * Hands work to a background worker, durably. Call it in the transaction that makes the work
 * necessary: either both are stored or neither.
 */
public interface Outbox {

  void add(String topic, UUID subjectId);
}
