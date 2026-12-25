package com.cymbalvault.studio.application;

import com.cymbalvault.media.api.StudioPictures;
import com.cymbalvault.shared.domain.NotFoundException;
import com.cymbalvault.studio.domain.LookEntry;
import com.cymbalvault.studio.domain.LookPart;
import com.cymbalvault.studio.domain.LookRepository;
import com.cymbalvault.studio.domain.Placement;
import java.time.Clock;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;

/** The background and logo that all studio pictures share. The owner brings them. */
@Service
public class LookService {

  /** Backgrounds from any camera are shrunk to this before they are cropped. */
  private static final int LARGEST_BACKGROUND = 2400;

  private static final int LARGEST_LOGO = 1000;

  /**
   * @param picture a secret, short-lived link
   * @param placement null for the logo
   */
  public record LookPartView(LookPart part, String picture, Placement placement) {
    @Override
    public String toString() {
      return "LookPartView[part=" + part + "]";
    }
  }

  private final LookRepository looks;
  private final StudioPictures pictures;
  private final PictureComposer composer;
  private final Clock clock;

  LookService(
      LookRepository looks, StudioPictures pictures, PictureComposer composer, Clock clock) {
    this.looks = looks;
    this.pictures = pictures;
    this.composer = composer;
    this.clock = clock;
  }

  public List<LookPartView> current() {
    return looks.current().entries().stream()
        .map(entry ->
            new LookPartView(
                entry.part(), pictures.linkToSharedFile(entry.fileId()), entry.placement()))
        .toList();
  }

  /** Finished pictures stay as they are. A new background keeps the placement of the old one. */
  public void replace(LookPart part, byte[] upload) {
    byte[] png =
        part.background()
            ? composer.background(pictures.prepare(upload, LARGEST_BACKGROUND))
            : pictures.prepare(upload, LARGEST_LOGO);
    Placement placement =
        part.background()
            ? looks.current().part(part).map(LookEntry::placement).orElse(Placement.USUAL)
            : null;
    UUID fileId = UUID.randomUUID();
    pictures.keepSharedFile(fileId, png);
    looks.add(new LookEntry(UUID.randomUUID(), part, fileId, placement, clock.instant()));
  }

  public void place(LookPart part, Placement placement) {
    LookEntry entry =
        looks
            .current()
            .part(part)
            .filter(found -> found.part().background())
            .orElseThrow(() ->
                new NotFoundException("background_not_found", "This background doesn't exist"));
    looks.add(new LookEntry(UUID.randomUUID(), part, entry.fileId(), placement, clock.instant()));
  }
}
