package com.cymbalvault.media.application;

import com.cymbalvault.media.api.StudioPictures;
import com.cymbalvault.media.application.PictureOptimizer.UnusablePictureException;
import com.cymbalvault.media.domain.FileFormat;
import com.cymbalvault.media.domain.MediaAsset;
import com.cymbalvault.media.domain.MediaAssetRepository;
import com.cymbalvault.media.domain.MediaKind;
import com.cymbalvault.media.domain.MediaStatus;
import com.cymbalvault.media.domain.Variant;
import com.cymbalvault.shared.application.DomainEventPublisher;
import com.cymbalvault.shared.application.Outbox;
import com.cymbalvault.shared.domain.NotFoundException;
import com.cymbalvault.shared.domain.RuleViolationException;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Service
class StudioPictureService implements StudioPictures {

  private final MediaAssetRepository assets;
  private final MediaStore store;
  private final PictureOptimizer optimizer;
  private final Outbox outbox;
  private final DomainEventPublisher events;
  private final TransactionTemplate transaction;
  private final Clock clock;

  StudioPictureService(
      MediaAssetRepository assets,
      MediaStore store,
      PictureOptimizer optimizer,
      Outbox outbox,
      DomainEventPublisher events,
      PlatformTransactionManager transactions,
      Clock clock) {
    this.assets = assets;
    this.store = store;
    this.optimizer = optimizer;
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
  public Optional<Source> mainPhoto(UUID cymbalId) {
    List<MediaAsset> all = assets.findUploaded(List.of(cymbalId));
    return all.stream()
        .filter(asset -> asset.canBeCover() && asset.coverChosenAt() != null)
        .max(Comparator.comparing(MediaAsset::coverChosenAt))
        .map(asset -> asset.derivedFromId() == null ? asset.id() : asset.derivedFromId())
        .flatMap(this::source)
        .or(() ->
            all.stream()
                .filter(asset -> asset.kind() == MediaKind.PHOTO && asset.canBeCover())
                .findFirst()
                .flatMap(asset -> source(asset.id())));
  }

  @Override
  public byte[] workingPicture(UUID mediaId, int maxPixels) {
    MediaAsset photo = require(mediaId);
    return withFile(
        original -> store.download(photo.originalKey(), original),
        original -> {
          optimizer.inspect(original);
          return optimizer.losslessCopy(original, photo.orientation().turned(), maxPixels);
        });
  }

  @Override
  public byte[] webp(byte[] png) {
    return withFile(
        file -> Files.write(file, png),
        file -> optimizer.render(file, false, Variant.STANDARD).webp());
  }

  @Override
  public void keepWorkFile(
      UUID sourceId, UUID workId, String name, byte[] content, String contentType) {
    store.put(require(sourceId).workFileKey(workId, name), content, contentType);
  }

  @Override
  public String linkToWorkFile(UUID sourceId, UUID workId, String name) {
    return store.link(require(sourceId).workFileKey(workId, name));
  }

  @Override
  public byte[] readWorkFile(UUID sourceId, UUID workId, String name) {
    return read(require(sourceId).workFileKey(workId, name));
  }

  @Override
  public byte[] prepare(byte[] upload, int maxPixels) {
    if (FileFormat.detect(upload).filter(FileFormat::isImage).isEmpty()) {
      throw new RuleViolationException(
          "media_type_unsupported", "Use a JPEG, PNG, HEIC or WebP picture");
    }
    try {
      return withFile(
          file -> Files.write(file, upload),
          file -> {
            optimizer.inspect(file);
            return optimizer.losslessCopy(file, false, maxPixels);
          });
    } catch (UnusablePictureException exception) {
      throw new RuleViolationException("picture_unusable", exception.getMessage());
    }
  }

  @Override
  public void keepSharedFile(UUID id, byte[] png) {
    store.put(sharedKey(id), png, FileFormat.PNG.contentType());
  }

  @Override
  public byte[] readSharedFile(UUID id) {
    return read(sharedKey(id));
  }

  @Override
  public String linkToSharedFile(UUID id) {
    return store.link(sharedKey(id));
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

  /** Below "cymbals", where the application may write. No cymbal has this name instead of an id. */
  private static String sharedKey(UUID id) {
    return "cymbals/studio/" + id + ".png";
  }

  private byte[] read(String key) {
    return withFile(file -> store.download(key, file), Files::readAllBytes);
  }

  private interface FileUse<T> {
    T apply(Path file) throws IOException;
  }

  private interface FileFill {
    void accept(Path file) throws IOException;
  }

  private static <T> T withFile(FileFill fill, FileUse<T> use) {
    try {
      Path file = Files.createTempFile("cymbal-vault-", ".picture");
      try {
        fill.accept(file);
        return use.apply(file);
      } finally {
        Files.deleteIfExists(file);
      }
    } catch (IOException exception) {
      throw new UncheckedIOException(exception);
    }
  }

  private MediaAsset require(UUID mediaId) {
    return photo(mediaId)
        .orElseThrow(() -> new NotFoundException("media_not_found", "File not found"));
  }

  private Optional<MediaAsset> photo(UUID mediaId) {
    return assets
        .findById(mediaId)
        .filter(asset -> asset.status() == MediaStatus.READY && asset.cymbalId() != null)
        .filter(asset -> asset.kind() == MediaKind.PHOTO || asset.kind() == MediaKind.INSPECTION);
  }
}
