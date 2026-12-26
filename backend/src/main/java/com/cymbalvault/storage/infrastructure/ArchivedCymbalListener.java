package com.cymbalvault.storage.infrastructure;

import com.cymbalvault.collection.api.CymbalArchived;
import com.cymbalvault.storage.application.DrawerService;
import com.cymbalvault.storage.application.StorageService;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * An archived cymbal has left the collection, so its place becomes free. Runs in the transaction
 * that archives it: either both happen or neither.
 */
@Component
class ArchivedCymbalListener {

  private final StorageService storage;
  private final DrawerService drawers;

  ArchivedCymbalListener(StorageService storage, DrawerService drawers) {
    this.storage = storage;
    this.drawers = drawers;
  }

  @EventListener
  void on(CymbalArchived event) {
    storage.release(event.cymbalId());
    drawers.release(event.cymbalId());
  }
}
