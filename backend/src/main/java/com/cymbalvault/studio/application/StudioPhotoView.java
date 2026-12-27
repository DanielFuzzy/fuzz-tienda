package com.cymbalvault.studio.application;

import com.cymbalvault.studio.domain.Composition.Layout;
import com.cymbalvault.studio.domain.Concern;
import com.cymbalvault.studio.domain.Profile;
import com.cymbalvault.studio.domain.StudioStatus;
import com.cymbalvault.studio.domain.StudioView;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * @param automatic whether the app started and possibly accepted it without the owner
 * @param view before the review a suggestion, or null
 * @param choices what the photo can be used as
 * @param preview a secret, short-lived link to the cymbal alone, or null
 * @param backgrounds those that this photo can be put in front of. Empty before the review
 * @param noBackground why there are none, or null
 * @param result the finished picture that counts at the moment, or null
 * @param earlier pictures that were made of this photo before, newest first
 */
public record StudioPhotoView(
    UUID id,
    UUID sourceId,
    String fileName,
    StudioStatus status,
    boolean automatic,
    Profile profile,
    StudioView view,
    List<StudioView> choices,
    Set<Concern> concerns,
    String failure,
    String preview,
    List<Choice> backgrounds,
    String noBackground,
    MadePicture result,
    List<MadePicture> earlier,
    long version) {

  public record Choice(UUID id, String name) {}

  /**
   * @param picture a secret, short-lived link
   * @param backgroundPicture the same for the background alone
   * @param trueToSize false when the size could not be calculated from the diameter
   */
  public record MadePicture(
      UUID id,
      String picture,
      UUID backgroundId,
      String background,
      String backgroundPicture,
      Layout layout,
      long seed,
      boolean trueToSize,
      Instant createdAt) {
    @Override
    public String toString() {
      return "MadePicture[id=" + id + "]";
    }
  }

  @Override
  public String toString() {
    return "StudioPhotoView[id=" + id + "]";
  }
}
