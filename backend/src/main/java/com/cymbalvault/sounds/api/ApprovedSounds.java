package com.cymbalvault.sounds.api;

import java.util.List;
import java.util.UUID;

/** The sounds of a cymbal that the owner has approved for everybody. Nothing else gets here. */
public interface ApprovedSounds {

  /**
   * @param id changes with every version, so that a player never keeps an old one
   * @param key what is played. It never changes
   * @param label what it is called
   * @param x where the stick strikes, as a share of the cymbal, or null when nothing strikes it
   * @param peaks for drawing it, from 0 to 100
   */
  record ApprovedSound(
      UUID id, String key, String label, Double x, Double y, double seconds, List<Integer> peaks) {}

  /** In their order. Empty when there are none. */
  List<ApprovedSound> of(UUID cymbalId);

  /** An MP3. Fails unless the sound is approved and belongs to this cymbal. */
  byte[] file(UUID cymbalId, UUID soundId);
}
