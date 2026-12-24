package com.cymbalvault.media.application;

import com.cymbalvault.media.application.MediaView.Links;
import com.cymbalvault.media.domain.MediaAsset;
import com.cymbalvault.media.domain.MediaAssetRepository;
import com.cymbalvault.media.domain.MediaKind;
import com.cymbalvault.media.domain.MediaStatus;
import com.cymbalvault.media.domain.Variant;
import com.cymbalvault.media.domain.VariantFacts;
import com.cymbalvault.shared.domain.NotFoundException;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

@Service
public class MediaQueries {

  public record Cover(UUID cymbalId, String thumbnail) {}

  /** The latest choice wins. Without any choice, the first photo does. */
  private static final Comparator<MediaAsset> COVER_ORDER =
      Comparator.comparing(
              MediaAsset::coverChosenAt, Comparator.nullsLast(Comparator.reverseOrder()))
          .thenComparing(MediaAsset::uploadedAt);

  private final MediaAssetRepository assets;
  private final MediaStore store;

  MediaQueries(MediaAssetRepository assets, MediaStore store) {
    this.assets = assets;
    this.store = store;
  }

  public List<MediaView> ofCymbal(UUID cymbalId) {
    List<MediaAsset> all = assets.findUploaded(List.of(cymbalId));
    UUID cover = coverOf(all).map(MediaAsset::id).orElse(null);
    return all.stream().map(asset -> view(asset, asset.id().equals(cover))).toList();
  }

  public List<MediaView> evidenceFor(UUID acquisitionId) {
    return assets.findEvidence(acquisitionId).stream().map(asset -> view(asset, false)).toList();
  }

  public List<MediaView> ofIntake(UUID intakeId) {
    return assets.findIntake(intakeId).stream().map(asset -> view(asset, false)).toList();
  }

  public MediaStatus statusOf(UUID mediaId) {
    return assets
        .findById(mediaId)
        .orElseThrow(() -> new NotFoundException("media_not_found", "File not found"))
        .status();
  }

  /** Cymbals without a photo are absent. */
  public List<Cover> covers(Collection<UUID> cymbalIds) {
    Map<UUID, List<MediaAsset>> byCymbal =
        assets.findUploaded(cymbalIds).stream()
            .collect(Collectors.groupingBy(MediaAsset::cymbalId));
    return byCymbal.values().stream()
        .map(MediaQueries::coverOf)
        .flatMap(Optional::stream)
        .map(asset -> new Cover(asset.cymbalId(), store.link(asset.variantKey(Variant.THUMBNAIL))))
        .toList();
  }

  private static Optional<MediaAsset> coverOf(List<MediaAsset> ofOneCymbal) {
    return ofOneCymbal.stream()
        .filter(asset -> asset.kind() == MediaKind.PHOTO && asset.status() == MediaStatus.READY)
        .min(COVER_ORDER);
  }

  private MediaView view(MediaAsset asset, boolean cover) {
    VariantFacts largest = asset.variants().get(Variant.DETAIL);
    return new MediaView(
        asset.id(),
        asset.kind(),
        asset.status(),
        asset.fileName(),
        asset.sizeBytes(),
        asset.uploadedAt(),
        asset.failure(),
        asset.details(),
        cover,
        largest == null ? null : largest.width(),
        largest == null ? null : largest.height(),
        new Links(
            variantLink(asset, Variant.THUMBNAIL),
            variantLink(asset, Variant.STANDARD),
            variantLink(asset, Variant.DETAIL),
            asset.format().isImage() ? null : store.link(asset.originalKey()),
            store.downloadLink(asset.originalKey(), asset.fileName())),
        asset.version());
  }

  private String variantLink(MediaAsset asset, Variant variant) {
    return asset.variants().containsKey(variant) ? store.link(asset.variantKey(variant)) : null;
  }
}
