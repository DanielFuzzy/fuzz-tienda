package com.cymbalvault.identity.application;

import com.cymbalvault.collection.api.CymbalDirectory;
import com.cymbalvault.collection.api.CymbalDirectory.CymbalReference;
import com.cymbalvault.identity.api.QrLabelling;
import com.cymbalvault.identity.domain.QrLabel;
import com.cymbalvault.identity.domain.QrLabelRepository;
import com.cymbalvault.identity.domain.QrPayload;
import com.cymbalvault.identity.domain.VaultAddress;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The same rules as for a label that is scanned later. */
@Service
@Transactional
class LabellingService implements QrLabelling {

  private final QrLabelRepository labels;
  private final QrLabelService service;
  private final CymbalDirectory cymbals;
  private final VaultAddress vault;

  LabellingService(
      QrLabelRepository labels,
      QrLabelService service,
      CymbalDirectory cymbals,
      VaultAddress vault) {
    this.labels = labels;
    this.service = service;
    this.cymbals = cymbals;
    this.vault = vault;
  }

  @Override
  @Transactional(readOnly = true)
  public LabelFacts look(String text) {
    QrPayload payload = new QrPayload(text);
    return labels
        .findByPayload(payload)
        .map(this::facts)
        .orElseGet(() ->
            new LabelFacts(vault.covers(payload) ? State.NOT_ISSUED : State.NEW, null, null, null));
  }

  private LabelFacts facts(QrLabel label) {
    String name =
        label.cymbalId() == null
            ? null
            : cymbals.find(label.cymbalId()).map(CymbalReference::displayName).orElse(null);
    State state =
        switch (label.status()) {
          case AVAILABLE -> State.AVAILABLE;
          case ASSIGNED -> State.ASSIGNED;
          case LOST -> State.LOST;
          case RETIRED -> State.RETIRED;
        };
    return new LabelFacts(state, label.id(), label.cymbalId(), name);
  }

  @Override
  public void label(UUID cymbalId, String payload) {
    service.linkScanned(new QrPayload(payload), cymbalId, null);
  }
}
