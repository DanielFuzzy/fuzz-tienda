package com.cymbalvault.marketwatch.application;

import com.cymbalvault.marketwatch.domain.CymbalScreen;
import com.cymbalvault.marketwatch.domain.ScreeningRepository;
import com.cymbalvault.marketwatch.domain.ScreeningRepository.Candidate;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Sets aside what searches for cymbals bring in that is none. Nothing is deleted. */
@Service
public class Screenings {

  static final int BATCH = 500;

  private final ScreeningRepository screenings;

  Screenings(ScreeningRepository screenings) {
    this.screenings = screenings;
  }

  /** Looks at finds that were just stored. Must run in their transaction. */
  void screen(List<UUID> offerIds) {
    if (offerIds.isEmpty()) {
      return;
    }
    for (Candidate each : screenings.candidates(offerIds)) {
      screenings.keep(
          each.offerId(),
          each.onlyCymbals()
              ? CymbalScreen.screen(each.title(), each.listedAs(), each.searched()).orElse(null)
              : null,
          CymbalScreen.RULES);
    }
  }

  /**
   * Looks at finds from before these rules, some at a time.
   *
   * @return how many there were
   */
  @Transactional
  public int screenOld() {
    List<UUID> old = screenings.unscreened(CymbalScreen.RULES, BATCH);
    screen(old);
    return old.size();
  }
}
