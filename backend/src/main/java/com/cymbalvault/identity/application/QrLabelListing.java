package com.cymbalvault.identity.application;

import com.cymbalvault.identity.domain.QrLabel;
import com.cymbalvault.identity.domain.QrStatus;
import com.cymbalvault.shared.application.PageResult;

/** Read port for browsing labels, newest first. */
public interface QrLabelListing {

  /** A null status lists every label. */
  PageResult<QrLabel> list(QrStatus status, int page, int size);
}
