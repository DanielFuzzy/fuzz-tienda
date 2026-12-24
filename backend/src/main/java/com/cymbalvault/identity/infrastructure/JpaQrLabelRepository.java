package com.cymbalvault.identity.infrastructure;

import com.cymbalvault.identity.application.QrLabelListing;
import com.cymbalvault.identity.domain.PublicCode;
import com.cymbalvault.identity.domain.QrLabel;
import com.cymbalvault.identity.domain.QrLabelRepository;
import com.cymbalvault.identity.domain.QrPayload;
import com.cymbalvault.identity.domain.QrStatus;
import com.cymbalvault.shared.application.PageResult;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Repository;

@Repository
class JpaQrLabelRepository implements QrLabelRepository, QrLabelListing {

  private final QrLabelJpaRepository jpa;

  JpaQrLabelRepository(QrLabelJpaRepository jpa) {
    this.jpa = jpa;
  }

  @Override
  public Optional<QrLabel> findById(UUID id) {
    return jpa.findById(id).map(JpaQrLabelRepository::toDomain);
  }

  @Override
  public Optional<QrLabel> findByPayload(QrPayload payload) {
    return jpa.findByLookupKey(payload.lookupKey()).map(JpaQrLabelRepository::toDomain);
  }

  @Override
  public Optional<QrLabel> findByPublicCode(PublicCode code) {
    return jpa.findByPublicCode(code.value()).map(JpaQrLabelRepository::toDomain);
  }

  @Override
  public Optional<QrLabel> findByCymbal(UUID cymbalId) {
    return jpa.findByCymbalId(cymbalId).map(JpaQrLabelRepository::toDomain);
  }

  @Override
  public PageResult<QrLabel> list(QrStatus status, int page, int size) {
    PageRequest request =
        PageRequest.of(page, size, Sort.by(Sort.Order.desc("registeredAt"), Sort.Order.asc("id")));
    Page<QrLabelEntity> found =
        status == null ? jpa.findAll(request) : jpa.findByStatus(status, request);
    return new PageResult<>(
        found.map(JpaQrLabelRepository::toDomain).getContent(),
        found.getTotalElements(),
        page,
        size);
  }

  @Override
  public void save(QrLabel label) {
    QrLabelEntity entity =
        label.version() == null ? new QrLabelEntity() : jpa.findById(label.id()).orElseThrow();
    entity.id = label.id();
    entity.origin = label.origin();
    entity.payload = label.payload().text();
    entity.lookupKey = label.payload().lookupKey();
    entity.publicCode = label.publicCode() == null ? null : label.publicCode().value();
    entity.status = label.status();
    entity.cymbalId = label.cymbalId();
    entity.registeredAt = label.registeredAt();
    jpa.saveAndFlush(entity);
  }

  private static QrLabel toDomain(QrLabelEntity entity) {
    return QrLabel.reconstitute(
        entity.id,
        entity.origin,
        new QrPayload(entity.payload),
        entity.publicCode == null ? null : new PublicCode(entity.publicCode),
        entity.registeredAt,
        entity.status,
        entity.cymbalId,
        entity.version);
  }
}
