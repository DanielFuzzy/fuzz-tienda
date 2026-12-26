package com.cymbalvault.studio.application;

import com.cymbalvault.media.api.StudioPictures;
import com.cymbalvault.studio.api.CymbalFaces;
import com.cymbalvault.studio.domain.StudioPhoto;
import com.cymbalvault.studio.domain.StudioPhotoRepository;
import java.util.Collection;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;

@Service
public class FaceService implements CymbalFaces {

  /** Secret, short-lived links, or null for a side that was never photographed or accepted. */
  public record FaceView(UUID cymbalId, String front, String back) {
    @Override
    public String toString() {
      return "FaceView[cymbalId=" + cymbalId + "]";
    }
  }

  private final StudioPhotoRepository photos;
  private final StudioPictures pictures;

  FaceService(StudioPhotoRepository photos, StudioPictures pictures) {
    this.photos = photos;
    this.pictures = pictures;
  }

  public List<FaceView> views(Collection<UUID> cymbalIds) {
    return latest(cymbalIds).entrySet().stream()
        .map(each ->
            new FaceView(
                each.getKey(),
                link(each.getValue().get(Side.FRONT)),
                link(each.getValue().get(Side.BACK))))
        .toList();
  }

  @Override
  public Map<UUID, Map<Side, UUID>> of(Collection<UUID> cymbalIds) {
    Map<UUID, Map<Side, UUID>> found = new HashMap<>();
    latest(cymbalIds)
        .forEach((cymbal, sides) -> {
          Map<Side, UUID> ids = new EnumMap<>(Side.class);
          sides.forEach((side, photo) -> ids.put(side, photo.id()));
          found.put(cymbal, ids);
        });
    return found;
  }

  @Override
  public Optional<byte[]> picture(UUID cymbalId, Side side) {
    return Optional.ofNullable(latest(List.of(cymbalId)).get(cymbalId))
        .map(sides -> sides.get(side))
        .map(photo -> pictures.readWorkFile(photo.sourceId(), photo.id(), FaceJob.FILE));
  }

  /** The latest accepted photo of a side wins, unless its source was removed. */
  private Map<UUID, Map<Side, StudioPhoto>> latest(Collection<UUID> cymbalIds) {
    Map<UUID, Map<Side, StudioPhoto>> found = new HashMap<>();
    for (StudioPhoto photo : photos.findWithFace(cymbalIds)) {
      Map<Side, StudioPhoto> sides =
          found.computeIfAbsent(photo.cymbalId(), _ -> new EnumMap<>(Side.class));
      Side side = Side.valueOf(photo.view().name());
      if (!sides.containsKey(side) && pictures.source(photo.sourceId()).isPresent()) {
        sides.put(side, photo);
      }
    }
    found.values().removeIf(Map::isEmpty);
    return found;
  }

  private String link(StudioPhoto photo) {
    return photo == null
        ? null
        : pictures.linkToWorkFile(photo.sourceId(), photo.id(), FaceJob.FILE);
  }
}
