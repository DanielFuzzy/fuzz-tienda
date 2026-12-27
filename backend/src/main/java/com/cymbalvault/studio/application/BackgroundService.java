package com.cymbalvault.studio.application;

import com.cymbalvault.media.api.StudioPictures;
import com.cymbalvault.shared.domain.NotFoundException;
import com.cymbalvault.studio.domain.Background;
import com.cymbalvault.studio.domain.Background.Settings;
import com.cymbalvault.studio.domain.BackgroundRepository;
import com.cymbalvault.studio.domain.Light;
import com.cymbalvault.studio.domain.Logo;
import com.cymbalvault.studio.domain.LogoRepository;
import com.cymbalvault.studio.domain.Placement;
import com.cymbalvault.studio.domain.Profile;
import com.cymbalvault.studio.domain.StudioView;
import com.cymbalvault.studio.domain.Variation;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;

/** The backgrounds and the logo of the studio pictures. The owner brings them. */
@Service
public class BackgroundService {

  /** Photos from any camera are shrunk to this before they are cropped. */
  private static final int LARGEST_BACKGROUND = 2400;

  private static final int LARGEST_LOGO = 1000;

  /**
   * @param picture a secret, short-lived link
   */
  public record BackgroundView(UUID id, String picture, Instant createdAt, Settings settings) {
    @Override
    public String toString() {
      return "BackgroundView[id=" + id + "]";
    }
  }

  private final BackgroundRepository backgrounds;
  private final LogoRepository logos;
  private final StudioPictures pictures;
  private final PictureComposer composer;
  private final Clock clock;

  BackgroundService(
      BackgroundRepository backgrounds,
      LogoRepository logos,
      StudioPictures pictures,
      PictureComposer composer,
      Clock clock) {
    this.backgrounds = backgrounds;
    this.logos = logos;
    this.pictures = pictures;
    this.composer = composer;
    this.clock = clock;
  }

  public List<BackgroundView> all() {
    return backgrounds.all().stream()
        .map(each ->
            new BackgroundView(
                each.id(),
                pictures.linkToSharedFile(each.fileId()),
                each.createdAt(),
                each.settings()))
        .toList();
  }

  /** It is used only after the owner has set it up and switched it on. */
  public UUID add(String name, byte[] upload) {
    byte[] png = composer.background(pictures.prepare(upload, LARGEST_BACKGROUND));
    UUID fileId = UUID.randomUUID();
    pictures.keepSharedFile(fileId, png);
    Settings settings =
        new Settings(
            name,
            Set.of(Profile.SINGLE_CYMBAL),
            Set.of(StudioView.FRONT),
            Placement.USUAL,
            null,
            Light.LEFT,
            Variation.USUAL,
            false);
    Background background = new Background(UUID.randomUUID(), fileId, clock.instant(), settings);
    backgrounds.add(background);
    return background.id();
  }

  /** Finished pictures stay as they are. */
  public void change(UUID id, Settings settings) {
    if (!backgrounds.change(id, settings)) {
      throw new NotFoundException("background_not_found", "This background doesn't exist");
    }
  }

  /** A secret, short-lived link, or nothing if there is no logo. */
  public Optional<String> logo() {
    return logos.current().map(logo -> pictures.linkToSharedFile(logo.fileId()));
  }

  public void replaceLogo(byte[] upload) {
    byte[] png = pictures.prepare(upload, LARGEST_LOGO);
    UUID fileId = UUID.randomUUID();
    pictures.keepSharedFile(fileId, png);
    logos.add(new Logo(UUID.randomUUID(), fileId, clock.instant()));
  }
}
