package com.cymbalvault.media.application;

import com.cymbalvault.media.api.SalePhotos;
import com.cymbalvault.media.domain.MediaAsset;
import com.cymbalvault.media.domain.MediaAssetRepository;
import com.cymbalvault.media.domain.MediaKind;
import com.cymbalvault.media.domain.MediaStatus;
import com.cymbalvault.shared.domain.NotFoundException;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

@Service
class SalePhotoService implements SalePhotos {

  private final MediaAssetRepository assets;
  private final MediaQueries queries;
  private final MediaStore store;
  private final PictureOptimizer optimizer;

  SalePhotoService(
      MediaAssetRepository assets,
      MediaQueries queries,
      MediaStore store,
      PictureOptimizer optimizer) {
    this.assets = assets;
    this.queries = queries;
    this.store = store;
    this.optimizer = optimizer;
  }

  @Override
  public Choice ofCymbal(UUID cymbalId) {
    // Sorting is stable, so pictures of the same rank stay in the order they arrived.
    List<MediaView> usable =
        queries.ofCymbal(cymbalId).stream()
            .filter(each -> usable(each.kind(), each.status()))
            .sorted(Comparator.comparingInt(SalePhotoService::rank))
            .toList();
    Set<UUID> improved =
        usable.stream()
            .map(MediaView::derivedFrom)
            .filter(Objects::nonNull)
            .collect(Collectors.toSet());
    return new Choice(
        usable.stream().map(MediaView::id).toList(),
        usable.stream().map(MediaView::id).filter(id -> !improved.contains(id)).toList());
  }

  @Override
  public byte[] jpeg(UUID mediaId, int maxPixels) {
    MediaAsset asset =
        assets
            .findById(mediaId)
            .filter(each -> usable(each.kind(), each.status()))
            .orElseThrow(() -> new NotFoundException("media_not_found", "File not found"));
    try {
      Path file = Files.createTempFile("cymbal-vault-", ".picture");
      try {
        store.download(asset.originalKey(), file);
        return optimizer.jpegCopy(file, asset.orientation().turned(), maxPixels);
      } finally {
        Files.deleteIfExists(file);
      }
    } catch (IOException exception) {
      throw new UncheckedIOException(exception);
    }
  }

  private static boolean usable(MediaKind kind, MediaStatus status) {
    return status == MediaStatus.READY
        && (kind == MediaKind.PHOTO || kind == MediaKind.INSPECTION || kind == MediaKind.STUDIO);
  }

  private static int rank(MediaView picture) {
    int byKind =
        switch (picture.kind()) {
          case STUDIO -> 1;
          case PHOTO -> 3;
          default -> 5;
        };
    return picture.cover() ? byKind - 1 : byKind;
  }
}
