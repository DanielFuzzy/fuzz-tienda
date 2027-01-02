package com.cymbalvault.marketwatch.infrastructure;

import com.cymbalvault.marketwatch.application.ScoutScheduler;
import com.cymbalvault.marketwatch.application.Screenings;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * The small periodic step of Gear Scout: it only hands due work to the outbox, which does it. Tests
 * turn it off together with the rest of the background work.
 */
@Component
@ConditionalOnProperty(
    name = "cymbal-vault.background-work",
    havingValue = "true",
    matchIfMissing = true)
class ScoutTimer {

  private static final Logger log = LoggerFactory.getLogger(ScoutTimer.class);

  private final ScoutScheduler scheduler;
  private final Screenings screenings;

  ScoutTimer(ScoutScheduler scheduler, Screenings screenings) {
    this.scheduler = scheduler;
    this.screenings = screenings;
  }

  @Scheduled(initialDelay = 20_000, fixedDelay = 30_000)
  void queueDueSearches() {
    scheduler.queueDue();
  }

  @Scheduled(initialDelay = 60_000, fixedDelay = 900_000)
  void checkSavedOffers() {
    scheduler.queueChecks();
  }

  /** Finds from before the rules for cymbals, or before they changed. Usually there are none. */
  @Scheduled(initialDelay = 15_000, fixedDelay = 60_000)
  void screenOldFinds() {
    int looked = screenings.screenOld();
    if (looked > 0) {
      log.info("Looked at {} known finds with the current rules for cymbals", looked);
    }
  }

  @Scheduled(initialDelay = 120_000, fixedDelay = 21_600_000)
  void forgetOldContent() {
    int emptied = scheduler.forget();
    if (emptied > 0) {
      log.info("Removed provider content of {} offers that may not be kept longer", emptied);
    }
  }
}
