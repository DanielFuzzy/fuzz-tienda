package com.cymbalvault.media.application;

import com.cymbalvault.media.api.MediaIntake;
import com.cymbalvault.media.domain.FileFormat;
import com.cymbalvault.media.domain.MediaAsset;
import com.cymbalvault.media.domain.MediaAssetRepository;
import com.cymbalvault.media.domain.MediaKind;
import com.cymbalvault.media.domain.MediaStatus;
import com.cymbalvault.media.domain.Variant;
import com.cymbalvault.shared.application.DomainEventPublisher;
import com.cymbalvault.shared.application.Outbox;
import com.cymbalvault.shared.domain.NotFoundException;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@Service
class IntakeService implements MediaIntake {

  private final MediaAssetRepository assets;
  private final MediaStore store;
  private final Outbox outbox;
  private final DomainEventPublisher events;
  private final TransactionTemplate transaction;
  private final Clock clock;

  IntakeService(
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
  @Transactional
  public Permission allowUpload(
      UUID intakeId, Purpose purpose, String fileName, String contentType, long sizeBytes) {
    FileFormat claimed = FileFormat.claimedBy(contentType).orElse(null);
    MediaAsset asset =
        MediaAsset.requestForIntake(
            intakeId,
            MediaKind.valueOf(purpose.name()),
            fileName,
            claimed,
            sizeBytes,
            clock.instant());
    assets.add(asset);
    // Signing happens locally, without a call to the store.
    var permission = store.allowUpload(asset.temporaryKey(), claimed.contentType(), sizeBytes);
    return new Permission(
        asset.id(), permission.url(), permission.headers(), permission.expiresAt());
  }

  /** The file is stored first. If the rest fails, the next attempt writes to the same place. */
  @Override
  public boolean store(UUID newMediaId, UUID intakeId, String fileName, byte[] content) {
    FileFormat format = FileFormat.detect(content).orElse(null);
    MediaKind kind = format == FileFormat.PDF ? MediaKind.EVIDENCE : MediaKind.PHOTO;
    if (format == null || !kind.accepts(format) || content.length > kind.maxBytes()) {
      return false;
    }
    if (assets.exists(newMediaId)) {
      return true;
    }
    MediaAsset asset =
        MediaAsset.receiveForIntake(
            newMediaId, intakeId, kind, fileName, format, content.length, clock.instant());
    store.put(asset.originalKey(), content, format.contentType());
    transaction.executeWithoutResult(_ -> {
      assets.add(asset);
      events.publishEventsOf(asset);
      if (asset.status() == MediaStatus.PROCESSING) {
        outbox.add(PictureJob.TOPIC, asset.id());
      }
    });
    return true;
  }

  @Override
  public List<IntakeFile> files(UUID intakeId) {
    return assets.findIntake(intakeId).stream()
        .map(asset ->
            new IntakeFile(
                asset.id(),
                asset.fileName(),
                Purpose.valueOf(asset.kind().name()),
                state(asset.status()),
                !asset.format().isImage(),
                asset.sizeBytes(),
                asset.codes() == null ? List.of() : asset.codes()))
        .toList();
  }

  @Override
  public List<UUID> waitingWith(String code) {
    return assets.findIntakesWith(code);
  }

  @Override
  public Content read(UUID mediaId) {
    MediaAsset asset =
        assets
            .findById(mediaId)
            .orElseThrow(() -> new NotFoundException("media_not_found", "File not found"));
    if (asset.format().isImage()) {
      long size = asset.variants().get(Variant.STANDARD).sizeBytes();
      return new Content(
          store.readStart(asset.variantKey(Variant.STANDARD), Math.toIntExact(size)), "image/webp");
    }
    return new Content(
        store.readStart(asset.originalKey(), Math.toIntExact(asset.sizeBytes())),
        asset.format().contentType());
  }

  @Override
  @Transactional
  public void suggestCover(UUID intakeId, UUID mediaId) {
    List<MediaAsset> all = assets.findIntake(intakeId);
    if (all.stream().anyMatch(asset -> asset.coverChosenAt() != null)) {
      return;
    }
    all.stream()
        .filter(asset -> asset.id().equals(mediaId) && asset.canBeCover())
        .forEach(asset -> {
          asset.chooseAsCover(clock.instant());
          assets.save(asset);
        });
  }

  @Override
  @Transactional
  public void sort(UUID fromIntakeId, Map<UUID, List<UUID>> mediaIdsByIntake) {
    List<MediaAsset> waiting = assets.findIntake(fromIntakeId);
    mediaIdsByIntake.forEach((intakeId, mediaIds) ->
        waiting.stream()
            .filter(asset -> mediaIds.contains(asset.id()))
            .forEach(asset -> {
              asset.sortInto(intakeId);
              assets.save(asset);
            }));
  }

  @Override
  @Transactional
  public void attach(UUID intakeId, UUID cymbalId, UUID acquisitionId) {
    change(intakeId, asset -> asset.attach(cymbalId, acquisitionId));
  }

  @Override
  @Transactional
  public void discard(UUID intakeId) {
    change(intakeId, asset -> asset.remove(clock.instant()));
  }

  private void change(UUID intakeId, Consumer<MediaAsset> change) {
    for (MediaAsset asset : assets.findIntake(intakeId)) {
      change.accept(asset);
      assets.save(asset);
    }
  }

  private static State state(MediaStatus status) {
    return switch (status) {
      case READY -> State.USABLE;
      case FAILED -> State.UNUSABLE;
      case PENDING, PROCESSING -> State.PREPARING;
    };
  }
}
