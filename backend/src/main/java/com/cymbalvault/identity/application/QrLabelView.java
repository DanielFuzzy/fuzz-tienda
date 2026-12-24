package com.cymbalvault.identity.application;

import com.cymbalvault.collection.api.CymbalDirectory.CymbalReference;
import com.cymbalvault.identity.domain.QrOrigin;
import com.cymbalvault.identity.domain.QrStatus;
import java.time.Instant;
import java.util.UUID;

/** The cymbal is null unless the label is assigned; the code is null for preprinted labels. */
public record QrLabelView(
    UUID id,
    QrOrigin origin,
    QrStatus status,
    String publicCode,
    String payload,
    CymbalReference cymbal,
    Instant registeredAt) {}
