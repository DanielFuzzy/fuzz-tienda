package com.cymbalvault.studio.application;

import com.cymbalvault.media.api.StudioPictures;
import com.cymbalvault.shared.application.OutboxHandler;
import com.cymbalvault.shared.domain.NotFoundException;
import com.cymbalvault.studio.application.PictureComposer.ComposingImpossibleException;
import com.cymbalvault.studio.domain.StudioPhoto;
import com.cymbalvault.studio.domain.StudioPhotoRepository;
import java.time.Clock;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Measures from where an accepted photo was taken and where its light came from. Without it, photos
 * are only ranked by how round the cymbal looks.
 */
@Component
class SightJob implements OutboxHandler {

  static final String TOPIC = "studio.sight";

  private static final Logger log = LoggerFactory.getLogger(SightJob.class);

  private final StudioPhotoRepository photos;
  private final StudioPictures pictures;
  private final ShotComposer composer;
  private final Clock clock;

  SightJob(
      StudioPhotoRepository photos, StudioPictures pictures, ShotComposer composer, Clock clock) {
    this.photos = photos;
    this.pictures = pictures;
    this.composer = composer;
    this.clock = clock;
  }

  @Override
  public String topic() {
    return TOPIC;
  }

  @Override
  public Queue queue() {
    return Queue.HEAVY;
  }

  @Override
  public void handle(UUID photoId) {
    photos.findById(photoId).filter(StudioPhoto::accepted).ifPresent(this::measure);
  }

  private void measure(StudioPhoto photo) {
    try {
      photos.keepSight(
          photo.id(),
          composer.sight(
              pictures.workingPicture(photo.sourceId(), CutOutJob.WORKING_SIZE),
              pictures.readWorkFile(photo.sourceId(), photo.id(), CutOutJob.MASK)),
          clock.instant());
    } catch (ComposingImpossibleException | NotFoundException exception) {
      log.warn("Studio photo {} can't be measured: {}", photo.id(), exception.getMessage());
    }
  }

  @Override
  public void giveUp(UUID photoId) {
    log.warn("Gave up measuring studio photo {}", photoId);
  }
}
