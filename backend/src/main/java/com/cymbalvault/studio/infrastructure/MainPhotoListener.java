package com.cymbalvault.studio.infrastructure;

import com.cymbalvault.collection.api.CymbalRegistered;
import com.cymbalvault.media.api.MainPictureChosen;
import com.cymbalvault.media.api.MediaProcessingCompleted;
import com.cymbalvault.studio.application.AutomaticCutOut;
import com.cymbalvault.studio.application.StudioService;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/** Notices every way in which a cymbal can get a main photo. */
@Component
class MainPhotoListener {

  private final AutomaticCutOut automatic;
  private final StudioService studio;

  MainPhotoListener(AutomaticCutOut automatic, StudioService studio) {
    this.automatic = automatic;
    this.studio = studio;
  }

  /** Photos of a scan are usually finished before the cymbal is registered. */
  @EventListener
  void on(CymbalRegistered event) {
    automatic.consider(event.cymbalId());
  }

  /** A photo that somebody has worked on is only prepared once more after it was turned. */
  @EventListener
  void on(MediaProcessingCompleted event) {
    if (event.cymbalId() != null) {
      studio.startAgain(event.cymbalId(), event.mediaId());
      automatic.consider(event.cymbalId());
    }
  }

  @EventListener
  void on(MainPictureChosen event) {
    automatic.consider(event.cymbalId());
  }
}
