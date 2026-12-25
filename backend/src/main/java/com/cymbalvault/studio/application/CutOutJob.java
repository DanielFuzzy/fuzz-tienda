package com.cymbalvault.studio.application;

import com.cymbalvault.media.api.StudioPictures;
import com.cymbalvault.shared.application.OutboxHandler;
import com.cymbalvault.shared.domain.NotFoundException;
import com.cymbalvault.studio.application.CymbalCutter.CutOut;
import com.cymbalvault.studio.application.CymbalCutter.CuttingImpossibleException;
import com.cymbalvault.studio.domain.StudioPhoto;
import com.cymbalvault.studio.domain.StudioPhotoRepository;
import com.cymbalvault.studio.domain.StudioStatus;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Cuts the cymbal out of one photo and leaves the result for the review. */
@Component
class CutOutJob implements OutboxHandler {

  static final String TOPIC = "studio.cut-out";
  static final String MASK = "mask.png";
  static final String PREVIEW = "preview.webp";

  /** Twice what a finished picture needs. The largest side in pixels. */
  private static final int WORKING_SIZE = 2400;

  private final StudioPhotoRepository photos;
  private final StudioPictures pictures;
  private final CymbalCutter cutter;
  private final TransactionTemplate transaction;

  CutOutJob(
      StudioPhotoRepository photos,
      StudioPictures pictures,
      CymbalCutter cutter,
      PlatformTransactionManager transactions) {
    this.photos = photos;
    this.pictures = pictures;
    this.cutter = cutter;
    this.transaction = new TransactionTemplate(transactions);
  }

  @Override
  public String topic() {
    return TOPIC;
  }

  @Override
  public boolean slow() {
    return true;
  }

  @Override
  public void handle(UUID photoId) {
    Optional<StudioPhoto> waiting = waiting(photoId);
    if (waiting.isEmpty()) {
      return;
    }
    UUID sourceId = waiting.get().sourceId();
    try {
      CutOut result = cutter.cut(pictures.workingPicture(sourceId, WORKING_SIZE));
      pictures.keepWorkFile(sourceId, photoId, MASK, result.mask(), "image/png");
      pictures.keepWorkFile(sourceId, photoId, PREVIEW, result.preview(), "image/webp");
      finish(photoId, photo -> photo.cutOut(result.measurements()));
    } catch (CuttingImpossibleException exception) {
      finish(photoId, photo -> photo.fail(exception.getMessage()));
    } catch (NotFoundException _) {
      finish(photoId, photo -> photo.fail("The photo was removed"));
    }
  }

  @Override
  public void giveUp(UUID photoId) {
    finish(photoId, photo -> photo.fail("The photo could not be cut out. Try again later"));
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
    return photos.findById(photoId).filter(photo -> photo.status() == StudioStatus.ANALYZING);
  }
}
