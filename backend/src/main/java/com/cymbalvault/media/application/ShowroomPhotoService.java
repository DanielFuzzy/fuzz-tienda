package com.cymbalvault.media.application;

import com.cymbalvault.media.api.ShowroomPhotos;
import com.cymbalvault.media.domain.MediaAsset;
import com.cymbalvault.media.domain.MediaAssetRepository;
import com.cymbalvault.media.domain.MediaKind;
import com.cymbalvault.media.domain.MediaStatus;
import com.cymbalvault.media.domain.Variant;
import com.cymbalvault.shared.domain.NotFoundException;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

@Service
class ShowroomPhotoService implements ShowroomPhotos {

  /** Studio pictures first, then the main photo, then the others as they arrived. */
  private static final Comparator<MediaAsset> BEST_FIRST =
      Comparator.comparing((MediaAsset asset) -> asset.kind() != MediaKind.STUDIO)
          .thenComparing(MediaAsset::coverChosenAt, Comparator.nullsLast(Comparator.reverseOrder()))
          .thenComparing(MediaAsset::uploadedAt);

  private final MediaAssetRepository assets;
  private final MediaStore store;

  ShowroomPhotoService(MediaAssetRepository assets, MediaStore store) {
    this.assets = assets;
    this.store = store;
  }

  @Override
  public Map<UUID, List<UUID>> of(Collection<UUID> cymbalIds) {
    List<MediaAsset> shown =
        assets.findUploaded(cymbalIds).stream().filter(ShowroomPhotoService::presentable).toList();
    Set<UUID> improved =
        shown.stream()
            .map(MediaAsset::derivedFromId)
            .filter(Objects::nonNull)
            .collect(Collectors.toSet());
    return shown.stream()
        .filter(asset -> !improved.contains(asset.id()))
        .sorted(BEST_FIRST)
        .collect(
            Collectors.groupingBy(
                MediaAsset::cymbalId, Collectors.mapping(MediaAsset::id, Collectors.toList())));
  }

  @Override
  public byte[] picture(UUID mediaId, Size size) {
    MediaAsset asset =
        assets
            .findById(mediaId)
            .filter(ShowroomPhotoService::presentable)
            .orElseThrow(() -> new NotFoundException("media_not_found", "File not found"));
    Variant variant = size == Size.SMALL ? Variant.THUMBNAIL : Variant.STANDARD;
    try {
      Path file = Files.createTempFile("cymbal-vault-", ".picture");
      try {
        store.download(asset.variantKey(variant), file);
        return Files.readAllBytes(file);
      } finally {
        Files.deleteIfExists(file);
      }
    } catch (IOException exception) {
      throw new UncheckedIOException(exception);
    }
  }

  private static boolean presentable(MediaAsset asset) {
    return asset.status() == MediaStatus.READY
        && (asset.kind() == MediaKind.PHOTO || asset.kind() == MediaKind.STUDIO);
  }
}
