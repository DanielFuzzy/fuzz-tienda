package com.cymbalvault.studio.infrastructure;

import com.cymbalvault.collection.api.CymbalRegistered;
import com.cymbalvault.media.api.MainPictureChosen;
import com.cymbalvault.media.api.MediaProcessingCompleted;
import com.cymbalvault.studio.application.AutomaticCutOut;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/** Notices every way in which a cymbal can get a main photo. */
@Component
class MainPhotoListener {

  private final AutomaticCutOut automatic;

  MainPhotoListener(AutomaticCutOut automatic) {
    this.automatic = automatic;
  }

  /** Photos of a scan are usually finished before the cymbal is registered. */
  @EventListener
  void on(CymbalRegistered event) {
    automatic.consider(event.cymbalId());
  }

  @EventListener
  void on(MediaProcessingCompleted event) {
    if (event.cymbalId() != null) {
      automatic.consider(event.cymbalId());
    }
  }

  @EventListener
  void on(MainPictureChosen event) {
    automatic.consider(event.cymbalId());
  }
}
