package com.cymbalvault.aiingestion.domain;

import java.util.List;
import java.util.UUID;

/**
 * Photos of one physical cymbal. Once confirmed it becomes a draft with the same id, which names
 * the cymbal from then on.
 *
 * @param confidence how sure the suggestion is, or null for a group of the owner
 * @param evidence what the photos have in common, or null
 */
public record PhotoGroup(UUID id, List<UUID> photos, Confidence confidence, String evidence) {

  private static final int MAX_EVIDENCE = 500;

  public PhotoGroup {
    photos = List.copyOf(photos);
    if (evidence != null && evidence.length() > MAX_EVIDENCE) {
      evidence = evidence.substring(0, MAX_EVIDENCE - 1) + "…";
    }
  }
}
