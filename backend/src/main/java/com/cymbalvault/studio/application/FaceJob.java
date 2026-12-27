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
 * Keeps the cymbal of an accepted photo as a small picture of its own. It depends only on the photo
 * and its mask, so doing it twice changes nothing. Without it, the photo itself is shown.
 */
@Component
class FaceJob implements OutboxHandler {

  static final String TOPIC = "studio.face";
  static final String FILE = "face.webp";

  private static final Logger log = LoggerFactory.getLogger(FaceJob.class);

  private final StudioPhotoRepository photos;
  private final StudioPictures pictures;
  private final PictureComposer composer;
  private final Clock clock;

  FaceJob(
      StudioPhotoRepository photos,
      StudioPictures pictures,
      PictureComposer composer,
      Clock clock) {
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
    photos.findById(photoId).filter(StudioPhoto::showsASide).ifPresent(this::keepFace);
  }

  private void keepFace(StudioPhoto photo) {
    try {
      byte[] face =
          composer.face(
              pictures.workingPicture(photo.sourceId(), CutOutJob.WORKING_SIZE),
              pictures.readWorkFile(photo.sourceId(), photo.id(), CutOutJob.MASK));
      pictures.keepWorkFile(photo.sourceId(), photo.id(), FILE, pictures.webp(face), "image/webp");
      photos.faceMade(photo.id(), clock.instant());
    } catch (ComposingImpossibleException | NotFoundException exception) {
      log.warn("No face for studio photo {}: {}", photo.id(), exception.getMessage());
    }
  }

  @Override
  public void giveUp(UUID photoId) {
    log.warn("Gave up making a face of studio photo {}", photoId);
  }
}
