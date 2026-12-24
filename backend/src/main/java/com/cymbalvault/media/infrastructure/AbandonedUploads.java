package com.cymbalvault.media.infrastructure;

import com.cymbalvault.media.domain.MediaAssetRepository;
import java.time.Clock;
import java.time.Duration;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Forgets uploads that never finished. The bucket's lifecycle rule removes their objects. */
@Component
class AbandonedUploads {

  private final MediaAssetRepository assets;
  private final Clock clock;

  AbandonedUploads(MediaAssetRepository assets, Clock clock) {
    this.assets = assets;
    this.clock = clock;
  }

  @Scheduled(initialDelay = 60_000, fixedDelay = 3_600_000)
  void forget() {
    assets.deletePendingBefore(clock.instant().minus(Duration.ofDays(1)));
  }
}
