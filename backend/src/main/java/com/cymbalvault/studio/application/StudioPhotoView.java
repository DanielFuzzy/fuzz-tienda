package com.cymbalvault.studio.application;

import com.cymbalvault.studio.domain.Concern;
import com.cymbalvault.studio.domain.StudioStatus;
import com.cymbalvault.studio.domain.StudioView;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * @param view before the review a suggestion, or null
 * @param choices what the photo can be used as
 * @param preview a secret, short-lived link to the cymbal alone, or null
 * @param result a secret, short-lived link to the finished picture, or null
 */
public record StudioPhotoView(
    UUID id,
    UUID sourceId,
    String fileName,
    StudioStatus status,
    StudioView view,
    List<StudioView> choices,
    Set<Concern> concerns,
    String failure,
    String preview,
    String result,
    long version) {
  @Override
  public String toString() {
    return "StudioPhotoView[id=" + id + "]";
  }
}
