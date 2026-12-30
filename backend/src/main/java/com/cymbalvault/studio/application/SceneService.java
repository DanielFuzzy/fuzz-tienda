package com.cymbalvault.studio.application;

import com.cymbalvault.media.api.StudioPictures;
import com.cymbalvault.shared.domain.NotFoundException;
import com.cymbalvault.studio.domain.Scene;
import com.cymbalvault.studio.domain.Scene.Origin;
import com.cymbalvault.studio.domain.SceneRepository;
import com.cymbalvault.studio.domain.ShootStyle;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;

/** The empty rooms of the photoshoots. */
@Service
public class SceneService {

  private static final int LARGEST = 2400;
  private static final String BUILT_IN = "/studio/scene-dark-premium.jpg";

  /**
   * @param picture a secret, short-lived link, or null for one that comes with the application
   */
  public record SceneView(
      UUID id,
      ShootStyle style,
      Origin origin,
      String provider,
      String model,
      Instant createdAt,
      String picture) {
    @Override
    public String toString() {
      return "SceneView[id=" + id + "]";
    }
  }

  private final SceneRepository scenes;
  private final StudioPictures pictures;
  private final Clock clock;

  SceneService(SceneRepository scenes, StudioPictures pictures, Clock clock) {
    this.scenes = scenes;
    this.pictures = pictures;
    this.clock = clock;
  }

  public List<SceneView> all() {
    return scenes.all().stream()
        .map(each ->
            new SceneView(
                each.id(),
                each.style(),
                each.origin(),
                each.provider(),
                each.model(),
                each.createdAt(),
                each.origin() == Origin.BUILT_IN ? null : pictures.linkToSharedFile(each.id())))
        .toList();
  }

  /** The owner's own picture of an empty room. */
  public UUID add(ShootStyle style, byte[] upload, String by) {
    byte[] png = pictures.prepare(upload, LARGEST);
    UUID id = UUID.randomUUID();
    pictures.keepSharedFile(id, png);
    scenes.add(
        new Scene(
            id,
            style,
            Origin.UPLOADED,
            null,
            null,
            null,
            null,
            null,
            Checksum.of(png),
            clock.instant(),
            by));
    return id;
  }

  /** The picture that comes with the application, as a JPEG. */
  public byte[] builtIn(UUID id) {
    Scene scene = require(id);
    if (scene.origin() != Origin.BUILT_IN) {
      throw missing();
    }
    return builtIn();
  }

  byte[] read(UUID id) {
    return require(id).origin() == Origin.BUILT_IN ? builtIn() : pictures.readSharedFile(id);
  }

  private static byte[] builtIn() {
    try (InputStream file = SceneService.class.getResourceAsStream(BUILT_IN)) {
      return file.readAllBytes();
    } catch (IOException exception) {
      throw new UncheckedIOException(exception);
    }
  }

  private Scene require(UUID id) {
    return scenes.find(id).orElseThrow(SceneService::missing);
  }

  private static NotFoundException missing() {
    return new NotFoundException("scene_not_found", "This room doesn't exist");
  }
}
