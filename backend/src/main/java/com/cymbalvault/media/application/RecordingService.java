package com.cymbalvault.media.application;

import com.cymbalvault.media.api.CymbalRecordings;
import com.cymbalvault.media.domain.MediaAsset;
import com.cymbalvault.media.domain.MediaAssetRepository;
import com.cymbalvault.media.domain.MediaKind;
import com.cymbalvault.media.domain.MediaStatus;
import com.cymbalvault.shared.domain.NotFoundException;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import org.springframework.stereotype.Service;

@Service
class RecordingService implements CymbalRecordings {

  private final MediaAssetRepository assets;
  private final MediaStore store;

  RecordingService(MediaAssetRepository assets, MediaStore store) {
    this.assets = assets;
    this.store = store;
  }

  @Override
  public Optional<Source> source(UUID mediaId) {
    return find(mediaId).map(RecordingService::source);
  }

  @Override
  public List<Source> of(Collection<UUID> cymbalIds) {
    return assets.findUploaded(cymbalIds).stream()
        .filter(RecordingService::usable)
        .map(RecordingService::source)
        .toList();
  }

  @Override
  public <T> T withOriginal(UUID mediaId, Function<Path, T> use) {
    return withFile(require(mediaId).originalKey(), use);
  }

  @Override
  public void keepWorkFile(
      UUID mediaId, UUID workId, String name, byte[] content, String contentType) {
    store.put(require(mediaId).workFileKey(workId, name), content, contentType);
  }

  @Override
  public byte[] readWorkFile(UUID mediaId, UUID workId, String name) {
    return withFile(
        require(mediaId).workFileKey(workId, name),
        file -> {
          try {
            return Files.readAllBytes(file);
          } catch (IOException exception) {
            throw new UncheckedIOException(exception);
          }
        });
  }

  @Override
  public String linkToWorkFile(UUID mediaId, UUID workId, String name) {
    return store.link(require(mediaId).workFileKey(workId, name));
  }

  @Override
  public String linkToOriginal(UUID mediaId) {
    return store.link(require(mediaId).originalKey());
  }

  private <T> T withFile(String key, Function<Path, T> use) {
    try {
      Path file = Files.createTempFile("cymbal-vault-", ".sound");
      try {
        store.download(key, file);
        return use.apply(file);
      } finally {
        Files.deleteIfExists(file);
      }
    } catch (IOException exception) {
      throw new UncheckedIOException(exception);
    }
  }

  private MediaAsset require(UUID mediaId) {
    return find(mediaId)
        .orElseThrow(() -> new NotFoundException("media_not_found", "File not found"));
  }

  private Optional<MediaAsset> find(UUID mediaId) {
    return assets.findById(mediaId).filter(RecordingService::usable);
  }

  private static boolean usable(MediaAsset asset) {
    return asset.kind() == MediaKind.RECORDING
        && asset.status() == MediaStatus.READY
        && asset.cymbalId() != null;
  }

  private static Source source(MediaAsset asset) {
    return new Source(
        asset.id(),
        asset.cymbalId(),
        asset.fileName(),
        asset.format().extension(),
        asset.sizeBytes(),
        asset.uploadedAt());
  }
}
