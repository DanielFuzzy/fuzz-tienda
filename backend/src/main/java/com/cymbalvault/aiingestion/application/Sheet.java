package com.cymbalvault.aiingestion.application;

import com.cymbalvault.acquisition.api.AcquisitionRecording.NewAcquisition;
import com.cymbalvault.collection.api.CymbalRegistration.NewCymbal;
import java.util.Map;
import java.util.UUID;

/**
 * Everything the owner has confirmed about a cymbal that is to be registered.
 *
 * @param acquisition its purchase, or null when none is recorded
 * @param finalValues what became of each reviewed proposal; null means it was not used
 * @param prepareListing whether a listing is written at once
 * @param label the decision about its QR label, or null when there was nothing to decide
 */
public record Sheet(
    NewCymbal cymbal,
    NewAcquisition acquisition,
    Map<UUID, String> finalValues,
    boolean prepareListing,
    LabelChoice label) {

  /** Something that has not arrived cannot be put away yet. */
  boolean isOnItsWay() {
    return acquisition != null && acquisition.delivery() != null;
  }
}
