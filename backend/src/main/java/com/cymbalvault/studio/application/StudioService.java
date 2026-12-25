package com.cymbalvault.studio.application;

import com.cymbalvault.collection.api.CymbalDirectory;
import com.cymbalvault.collection.api.CymbalDirectory.CymbalReference;
import com.cymbalvault.media.api.StudioPictures;
import com.cymbalvault.media.api.StudioPictures.Source;
import com.cymbalvault.shared.application.Outbox;
import com.cymbalvault.shared.domain.NotFoundException;
import com.cymbalvault.shared.domain.RuleViolationException;
import com.cymbalvault.studio.domain.Concern;
import com.cymbalvault.studio.domain.Measurements;
import com.cymbalvault.studio.domain.StudioPhoto;
import com.cymbalvault.studio.domain.StudioPhotoRepository;
import com.cymbalvault.studio.domain.StudioView;
import java.time.Clock;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Chooses photos of one cymbal, has them cut out, and keeps what the owner says about them. */
@Service
public class StudioService {

  private final StudioPhotoRepository photos;
  private final StudioPictures pictures;
  private final CymbalDirectory cymbals;
  private final CymbalCutter cutter;
  private final Outbox outbox;
  private final Clock clock;

  StudioService(
      StudioPhotoRepository photos,
      StudioPictures pictures,
      CymbalDirectory cymbals,
      CymbalCutter cutter,
      Outbox outbox,
      Clock clock) {
    this.photos = photos;
    this.pictures = pictures;
    this.cymbals = cymbals;
    this.cutter = cutter;
    this.outbox = outbox;
    this.clock = clock;
  }

  public boolean available() {
    return cutter.available();
  }

  /** Photos that are already on their way are left alone. */
  @Transactional
  public void start(UUID cymbalId, List<UUID> mediaIds) {
    if (!cutter.available()) {
      throw new RuleViolationException("studio_unavailable", "Cutting out is not set up");
    }
    CymbalReference cymbal =
        cymbals
            .find(cymbalId)
            .orElseThrow(() -> new NotFoundException("cymbal_not_found", "Cymbal not found"));
    if (cymbal.archived()) {
      throw new RuleViolationException(
          "cymbal_archived", "This cymbal is archived. Restore it before adding files");
    }
    for (UUID mediaId : mediaIds) {
      Source source =
          pictures
              .source(mediaId)
              .filter(found -> found.cymbalId().equals(cymbalId))
              .orElseThrow(() -> new NotFoundException("media_not_found", "File not found"));
      StudioPhoto photo = StudioPhoto.start(cymbalId, source.mediaId(), clock.instant());
      if (photos.add(photo)) {
        outbox.add(CutOutJob.TOPIC, photo.id());
      }
    }
  }

  @Transactional
  public void accept(UUID photoId, StudioView view, long expectedVersion) {
    change(
        photoId,
        photo -> {
          photo.requireVersion(expectedVersion);
          photo.accept(view);
        });
  }

  @Transactional
  public void reject(UUID photoId) {
    change(photoId, StudioPhoto::reject);
  }

  @Transactional
  public void retry(UUID photoId) {
    change(photoId, StudioPhoto::retry);
    outbox.add(CutOutJob.TOPIC, photoId);
  }

  /** Photos whose source was removed are left out. */
  public List<StudioPhotoView> ofCymbal(UUID cymbalId) {
    List<StudioPhoto> all = photos.findCurrent(cymbalId);
    return all.stream()
        .flatMap(photo ->
            pictures.source(photo.sourceId()).map(source -> view(photo, source, all)).stream())
        .toList();
  }

  private StudioPhotoView view(StudioPhoto photo, Source source, List<StudioPhoto> all) {
    Measurements measured = photo.measurements();
    return new StudioPhotoView(
        photo.id(),
        photo.sourceId(),
        source.fileName(),
        photo.status(),
        photo.view(),
        measured == null
            ? List.of()
            : Arrays.stream(StudioView.values())
                .filter(view -> view.whole() == measured.whole())
                .toList(),
        measured == null ? Set.of() : concerns(photo, all),
        photo.failure(),
        measured == null
            ? null
            : pictures.linkToWorkFile(photo.sourceId(), photo.id(), CutOutJob.PREVIEW),
        photo.version());
  }

  private static Set<Concern> concerns(StudioPhoto photo, List<StudioPhoto> all) {
    Set<Concern> concerns = EnumSet.noneOf(Concern.class);
    concerns.addAll(photo.measurements().concerns());
    boolean similar =
        all.stream()
            .filter(other -> !other.id().equals(photo.id()) && other.measurements() != null)
            .anyMatch(other -> photo.measurements().looksLike(other.measurements()));
    if (similar) {
      concerns.add(Concern.SIMILAR_PHOTO);
    }
    return concerns;
  }

  private void change(UUID photoId, Consumer<StudioPhoto> change) {
    StudioPhoto photo =
        photos
            .findById(photoId)
            .orElseThrow(() -> new NotFoundException("studio_photo_not_found", "Photo not found"));
    change.accept(photo);
    photos.save(photo);
  }
}
