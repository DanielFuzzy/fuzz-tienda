package com.cymbalvault.media.application;

import com.cymbalvault.acquisition.api.AcquisitionDirectory;
import com.cymbalvault.collection.api.CymbalDirectory;
import com.cymbalvault.collection.api.CymbalDirectory.CymbalReference;
import com.cymbalvault.media.application.MediaStore.StoredFile;
import com.cymbalvault.media.application.MediaStore.UploadPermission;
import com.cymbalvault.media.domain.FileFormat;
import com.cymbalvault.media.domain.MediaAsset;
import com.cymbalvault.media.domain.MediaAssetRepository;
import com.cymbalvault.media.domain.MediaDetails;
import com.cymbalvault.media.domain.MediaKind;
import com.cymbalvault.media.domain.MediaStatus;
import com.cymbalvault.shared.application.DomainEventPublisher;
import com.cymbalvault.shared.domain.NotFoundException;
import com.cymbalvault.shared.domain.RuleViolationException;
import java.time.Clock;
import java.util.UUID;
import java.util.function.Consumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Commands on photos and recordings. Talking to the file store happens outside transactions, so a
 * slow network never holds a database connection.
 */
@Service
public class MediaService {

  public record Upload(UUID mediaId, UploadPermission permission) {}

  private static final Logger log = LoggerFactory.getLogger(MediaService.class);

  private final MediaAssetRepository assets;
  private final MediaStore store;
  private final CymbalDirectory cymbals;
  private final AcquisitionDirectory acquisitions;
  private final Preparation preparation;
  private final DomainEventPublisher events;
  private final TransactionTemplate transaction;
  private final Clock clock;

  MediaService(
      MediaAssetRepository assets,
      MediaStore store,
      CymbalDirectory cymbals,
      AcquisitionDirectory acquisitions,
      Preparation preparation,
      DomainEventPublisher events,
      PlatformTransactionManager transactions,
      Clock clock) {
    this.assets = assets;
    this.store = store;
    this.cymbals = cymbals;
    this.acquisitions = acquisitions;
    this.preparation = preparation;
    this.events = events;
    this.transaction = new TransactionTemplate(transactions);
    this.clock = clock;
  }

  /** Allows one upload. The claimed type is only a first check; see {@link #completeUpload}. */
  public Upload requestUpload(
      UUID cymbalId, MediaKind kind, String fileName, String contentType, long sizeBytes) {
    return requestUpload(cymbalId, null, kind, fileName, contentType, sizeBytes);
  }

  /** Allows one receipt, screenshot or similar to be uploaded for an acquisition. */
  public Upload requestEvidence(
      UUID acquisitionId, String fileName, String contentType, long sizeBytes) {
    UUID cymbalId =
        acquisitions
            .cymbalOf(acquisitionId)
            .orElseThrow(
                () -> new NotFoundException("acquisition_not_found", "Acquisition not found"));
    return requestUpload(
        cymbalId, acquisitionId, MediaKind.EVIDENCE, fileName, contentType, sizeBytes);
  }

  private Upload requestUpload(
      UUID cymbalId,
      UUID acquisitionId,
      MediaKind kind,
      String fileName,
      String contentType,
      long sizeBytes) {
    CymbalReference cymbal =
        cymbals
            .find(cymbalId)
            .orElseThrow(() -> new NotFoundException("cymbal_not_found", "Cymbal not found"));
    if (cymbal.archived()) {
      throw new RuleViolationException(
          "cymbal_archived", "This cymbal is archived. Restore it before adding files");
    }
    FileFormat claimed = FileFormat.claimedBy(contentType).orElse(null);
    MediaAsset asset =
        MediaAsset.request(
            cymbalId, acquisitionId, kind, fileName, claimed, sizeBytes, clock.instant());
    transaction.executeWithoutResult(_ -> assets.add(asset));
    return new Upload(
        asset.id(), store.allowUpload(asset.temporaryKey(), claimed.contentType(), sizeBytes));
  }

  /**
   * Checks what was really uploaded and takes it into the vault. The browser can still write to the
   * temporary place for a while, so exactly the checked content is copied out of its reach.
   * Repeating the call is harmless.
   */
  public void completeUpload(UUID mediaId) {
    MediaAsset asset = load(mediaId);
    if (asset.status() != MediaStatus.PENDING) {
      return;
    }
    String temporary = asset.temporaryKey();
    StoredFile file =
        store
            .find(temporary)
            .orElseThrow(
                () -> new RuleViolationException("upload_missing", "The file has not arrived"));
    FileFormat actual =
        FileFormat.detect(store.readStart(temporary, FileFormat.SIGNATURE_BYTES)).orElse(null);
    if (file.sizeBytes() != asset.sizeBytes() || actual == null || !asset.kind().accepts(actual)) {
      discard(temporary);
      if (file.sizeBytes() != asset.sizeBytes()) {
        throw new RuleViolationException("upload_incomplete", "The file did not arrive complete");
      }
    }
    asset.confirmUpload(actual, clock.instant());
    store.copy(temporary, file.tag(), asset.originalKey(), actual.contentType());
    transaction.executeWithoutResult(_ -> {
      assets.save(asset);
      events.publishEventsOf(asset);
      if (asset.status() == MediaStatus.PROCESSING) {
        preparation.begin(asset);
      }
    });
    discard(temporary);
  }

  public void retryProcessing(UUID mediaId) {
    change(
        mediaId,
        asset -> {
          asset.retryProcessing();
          preparation.begin(asset);
        });
  }

  /**
   * The owner decides which way up a photo belongs. That counts more than any automatic answer.
   *
   * @param turned by 180 degrees, compared with the original
   */
  public void orient(UUID mediaId, long expectedVersion, boolean turned) {
    change(
        mediaId,
        asset -> {
          asset.requireVersion(expectedVersion);
          if (asset.confirmOrientation(turned)) {
            preparation.begin(asset);
          }
        });
  }

  public void describe(UUID mediaId, long expectedVersion, MediaDetails details) {
    change(
        mediaId,
        asset -> {
          asset.requireVersion(expectedVersion);
          asset.describe(details);
        });
  }

  public void chooseAsCover(UUID mediaId) {
    change(mediaId, asset -> asset.chooseAsCover(clock.instant()));
  }

  public void remove(UUID mediaId) {
    change(mediaId, asset -> asset.remove(clock.instant()));
  }

  private void change(UUID mediaId, Consumer<MediaAsset> change) {
    transaction.executeWithoutResult(_ -> {
      MediaAsset asset = load(mediaId);
      change.accept(asset);
      assets.save(asset);
      events.publishEventsOf(asset);
    });
  }

  private MediaAsset load(UUID mediaId) {
    return assets
        .findById(mediaId)
        .orElseThrow(() -> new NotFoundException("media_not_found", "File not found"));
  }

  /** Only tidiness: the store expires temporary objects by itself. */
  private void discard(String temporaryKey) {
    try {
      store.delete(temporaryKey);
    } catch (RuntimeException exception) {
      log.warn("Could not delete a temporary object: {}", exception.getMessage());
    }
  }
}
