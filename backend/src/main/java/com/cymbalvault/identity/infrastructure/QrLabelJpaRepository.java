package com.cymbalvault.identity.infrastructure;

import com.cymbalvault.identity.domain.QrStatus;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

interface QrLabelJpaRepository extends JpaRepository<QrLabelEntity, UUID> {

  Optional<QrLabelEntity> findByLookupKey(String lookupKey);

  Optional<QrLabelEntity> findByPublicCode(String publicCode);

  Optional<QrLabelEntity> findByCymbalId(UUID cymbalId);

  Page<QrLabelEntity> findByStatus(QrStatus status, Pageable pageable);
}
