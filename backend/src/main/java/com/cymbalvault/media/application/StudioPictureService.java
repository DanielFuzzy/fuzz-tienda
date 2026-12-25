package com.cymbalvault.media.application;

import com.cymbalvault.media.api.StudioPictures;
import com.cymbalvault.media.domain.FileFormat;
import com.cymbalvault.media.domain.MediaAsset;
import com.cymbalvault.media.domain.MediaAssetRepository;
import com.cymbalvault.media.domain.MediaKind;
import com.cymbalvault.media.domain.MediaStatus;
import com.cymbalvault.shared.application.DomainEventPublisher;
import com.cymbalvault.shared.application.Outbox;
import com.cymbalvault.shared.domain.NotFoundException;
import java.nio.file.Path;
import java.time.Clock;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Service
class StudioPictureService implements StudioPictures {

  private final MediaAssetRepository assets;
  private final MediaStore store;
  private final Outbox outbox;
  private final DomainEventPublisher events;
  private final TransactionTemplate transaction;
  private final Clock clock;

  StudioPictureService(
      MediaAssetRepository assets,
      MediaStore store,
      Outbox outbox,
      DomainEventPublisher events,
      PlatformTransactionManager transactions,
      Clock clock) {
    this.assets = assets;
    this.store = store;
    this.outbox = outbox;
    this.events = events;
    this.transaction = new TransactionTemplate(transactions);
    this.clock = clock;
  }

  @Override
  public Optional<Source> source(UUID mediaId) {
    return photo(mediaId).map(asset -> new Source(asset.id(), asset.cymbalId(), asset.fileName()));
  }

  @Override
  public void copyOriginal(UUID mediaId, Path target) {
    store.download(require(mediaId).originalKey(), target);
  }

  /** The file is stored first. If the rest fails, the next attempt writes to the same place. */
  @Override
  public void add(UUID newId, UUID sourceId, String fileName, byte[] png) {
    if (FileFormat.detect(png).orElse(null) != FileFormat.PNG) {
      throw new IllegalArgumentException("A studio picture must be a PNG");
    }
    if (assets.exists(newId)) {
      return;
    }
    MediaAsset made =
        require(sourceId).deriveStudioPicture(newId, fileName, png.length, clock.instant());
    store.put(made.originalKey(), png, FileFormat.PNG.contentType());
    transaction.executeWithoutResult(_ -> {
      assets.add(made);
      events.publishEventsOf(made);
      outbox.add(PictureJob.TOPIC, newId);
    });
  }

  private MediaAsset require(UUID mediaId) {
    return photo(mediaId)
        .orElseThrow(() -> new NotFoundException("media_not_found", "File not found"));
  }

  private Optional<MediaAsset> photo(UUID mediaId) {
    return assets
        .findById(mediaId)
        .filter(asset -> asset.status() != MediaStatus.PENDING && asset.cymbalId() != null)
        .filter(asset -> asset.kind() == MediaKind.PHOTO || asset.kind() == MediaKind.INSPECTION);
  }
}
