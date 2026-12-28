package com.cymbalvault.identity.api;

import java.util.UUID;

/** Labels a cymbal while it is being registered. */
public interface QrLabelling {

  enum State {
    /** Unknown to the vault. It is registered when it is assigned. */
    NEW,
    AVAILABLE,
    ASSIGNED,
    LOST,
    RETIRED,
    /** It has the address of this vault, but the vault never made it. */
    NOT_ISSUED
  }

  /**
   * What a code is at the moment.
   *
   * @param labelId null for a code that is not registered
   * @param cymbalId the cymbal it identifies, or null
   * @param cymbalName its name, or null
   */
  record LabelFacts(State state, UUID labelId, UUID cymbalId, String cymbalName) {}

  /** Changes nothing. */
  LabelFacts look(String payload);

  /**
   * Gives a cymbal without a label the one with exactly this content, and registers it if it is
   * new. Joins the caller's transaction. Fails when the label identifies another cymbal, is lost or
   * is retired.
   */
  void label(UUID cymbalId, String payload);
}
