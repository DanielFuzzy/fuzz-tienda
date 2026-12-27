package com.cymbalvault.studio.application;

import com.cymbalvault.media.api.StudioPictures;
import com.cymbalvault.shared.application.OutboxHandler;
import com.cymbalvault.shared.domain.NotFoundException;
import com.cymbalvault.studio.application.PictureComposer.ComposingImpossibleException;
import com.cymbalvault.studio.application.PictureComposer.Task;
import com.cymbalvault.studio.domain.Background;
import com.cymbalvault.studio.domain.BackgroundRepository;
import com.cymbalvault.studio.domain.Composition;
import com.cymbalvault.studio.domain.LogoRepository;
import com.cymbalvault.studio.domain.Measurements.Extent;
import com.cymbalvault.studio.domain.StudioPhoto;
import com.cymbalvault.studio.domain.StudioPhotoRepository;
import com.cymbalvault.studio.domain.StudioStatus;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Makes one finished picture and leaves it for the owner's approval. */
@Component
class ComposeJob implements OutboxHandler {

  static final String TOPIC = "studio.compose";

  private final StudioPhotoRepository photos;
  private final BackgroundRepository backgrounds;
  private final LogoRepository logos;
  private final StudioPictures pictures;
  private final PictureComposer composer;
  private final TransactionTemplate transaction;

  ComposeJob(
      StudioPhotoRepository photos,
      BackgroundRepository backgrounds,
      LogoRepository logos,
      StudioPictures pictures,
      PictureComposer composer,
      PlatformTransactionManager transactions) {
    this.photos = photos;
    this.backgrounds = backgrounds;
    this.logos = logos;
    this.pictures = pictures;
    this.composer = composer;
    this.transaction = new TransactionTemplate(transactions);
  }

  static String fileOf(UUID compositionId) {
    return "result-" + compositionId + ".png";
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
    Optional<StudioPhoto> waiting = waiting(photoId);
    if (waiting.isEmpty()) {
      return;
    }
    StudioPhoto photo = waiting.get();
    try {
      Composition composition = photos.findComposition(photo.resultId()).orElseThrow();
      Background background = backgrounds.find(composition.backgroundId()).orElseThrow();
      byte[] logo =
          composition
              .logoId()
              .flatMap(logos::find)
              .map(entry -> pictures.readSharedFile(entry.fileId()))
              .orElse(null);
      Extent extent = photo.measurements().extent();
      byte[] made =
          composer.compose(
              new Task(
                  pictures.workingPicture(photo.sourceId(), CutOutJob.WORKING_SIZE),
                  pictures.readWorkFile(photo.sourceId(), photoId, CutOutJob.MASK),
                  photo.view().whole(),
                  pictures.readSharedFile(background.fileId()),
                  composition.layout(),
                  extent == null ? null : extent.rimDiameter(),
                  logo));
      pictures.keepWorkFile(photo.sourceId(), photoId, fileOf(photo.resultId()), made, "image/png");
      finish(
          photoId,
          composed -> {
            composed.composed();
            photos.finished(composed.resultId());
          });
    } catch (ComposingImpossibleException exception) {
      finish(photoId, failed -> failed.failComposing(exception.getMessage()));
    } catch (NotFoundException _) {
      finish(photoId, failed -> failed.failComposing("The photo was removed"));
    }
  }

  @Override
  public void giveUp(UUID photoId) {
    finish(photoId, photo -> photo.failComposing("The picture could not be made. Try again later"));
  }

  private void finish(UUID photoId, Consumer<StudioPhoto> outcome) {
    transaction.executeWithoutResult(_ ->
        waiting(photoId)
            .ifPresent(photo -> {
              outcome.accept(photo);
              photos.save(photo);
            }));
  }

  private Optional<StudioPhoto> waiting(UUID photoId) {
    return photos.findById(photoId).filter(photo -> photo.status() == StudioStatus.COMPOSING);
  }
}
