package com.cymbalvault.identity.application;

import com.cymbalvault.collection.api.CymbalDirectory;
import com.cymbalvault.collection.api.CymbalDirectory.CymbalReference;
import com.cymbalvault.identity.domain.PublicCode;
import com.cymbalvault.identity.domain.QrLabel;
import com.cymbalvault.identity.domain.QrLabelRepository;
import com.cymbalvault.identity.domain.QrPayload;
import com.cymbalvault.identity.domain.QrStatus;
import com.cymbalvault.shared.application.PageResult;
import com.cymbalvault.shared.domain.NotFoundException;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Finds labels and names the cymbals they identify. */
@Service
@Transactional(readOnly = true)
public class QrLabelQueries {

  private final QrLabelRepository labels;
  private final QrLabelListing listing;
  private final CymbalDirectory cymbals;

  QrLabelQueries(QrLabelRepository labels, QrLabelListing listing, CymbalDirectory cymbals) {
    this.labels = labels;
    this.listing = listing;
    this.cymbals = cymbals;
  }

  public PageResult<QrLabelView> list(QrStatus status, int page, int size) {
    PageResult<QrLabel> found = listing.list(status, page, size);
    return new PageResult<>(views(found.items()), found.total(), page, size);
  }

  public QrLabelView label(UUID id) {
    return view(
        labels
            .findById(id)
            .orElseThrow(() -> new NotFoundException("label_not_found", "Label not found")));
  }

  public Optional<QrLabelView> labelOf(UUID cymbalId) {
    return labels.findByCymbal(cymbalId).map(this::view);
  }

  /** Identifies a scanned code by its exact content. */
  public QrLabelView resolve(QrPayload payload) {
    return view(labels.findByPayload(payload).orElseThrow(QrLabelQueries::unknownCode));
  }

  /** Identifies a generated label by the code in its address. */
  public QrLabelView resolve(PublicCode code) {
    return view(labels.findByPublicCode(code).orElseThrow(QrLabelQueries::unknownCode));
  }

  private static NotFoundException unknownCode() {
    return new NotFoundException("unknown_code", "The vault doesn't know this code");
  }

  private QrLabelView view(QrLabel label) {
    return views(List.of(label)).getFirst();
  }

  private List<QrLabelView> views(List<QrLabel> found) {
    Map<UUID, CymbalReference> names =
        cymbals.findAll(
            found.stream().map(QrLabel::cymbalId).filter(Objects::nonNull).distinct().toList());
    return found.stream()
        .map(label ->
            new QrLabelView(
                label.id(),
                label.origin(),
                label.status(),
                label.publicCode() == null ? null : label.publicCode().value(),
                label.payload().text(),
                label.cymbalId() == null ? null : names.get(label.cymbalId()),
                label.registeredAt()))
        .toList();
  }
}
