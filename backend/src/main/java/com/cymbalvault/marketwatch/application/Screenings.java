package com.cymbalvault.marketwatch.application;

import com.cymbalvault.marketwatch.domain.CymbalScreen;
import com.cymbalvault.marketwatch.domain.EquipmentCategory;
import com.cymbalvault.marketwatch.domain.Screening;
import com.cymbalvault.marketwatch.domain.ScreeningRepository;
import com.cymbalvault.marketwatch.domain.ScreeningRepository.Candidate;
import com.cymbalvault.marketwatch.domain.ScreeningRepository.FoundBy;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Tells what the owner wants from what searches bring in besides. Nothing is deleted. */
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
          reason(each).orElse(null),
          CymbalScreen.isCymbal(each.title(), each.listedAs()),
          CymbalScreen.RULES);
    }
  }

  private static Optional<Screening> reason(Candidate find) {
    boolean onlyCymbals =
        find.category() == EquipmentCategory.CYMBALS
            && find.searches().stream()
                .allMatch(search -> search.category() == EquipmentCategory.CYMBALS);
    String searched = find.searches().stream().map(FoundBy::words).collect(Collectors.joining(" "));
    return (onlyCymbals
            ? CymbalScreen.screen(find.title(), find.listedAs(), searched)
            : Optional.<Screening>empty())
        .or(() -> ownWord(find));
  }

  /** A find stays while one of the searches that found it has nothing against it. */
  private static Optional<Screening> ownWord(Candidate find) {
    List<Optional<String>> words =
        find.searches().stream().map(search -> search.leftOut().in(find.title())).toList();
    return words.isEmpty() || words.stream().anyMatch(Optional::isEmpty)
        ? Optional.empty()
        : words.getFirst().map(word -> new Screening(Screening.Reason.OWN_WORD, word));
  }

  /** Looks again at what a search found, after the owner changed it. */
  void screenAgain(UUID definitionId) {
    List<UUID> found = screenings.foundBy(definitionId);
    for (int from = 0; from < found.size(); from += BATCH) {
      screen(found.subList(from, Math.min(found.size(), from + BATCH)));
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
