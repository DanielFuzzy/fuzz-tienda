package com.cymbalvault.aiingestion.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cymbalvault.aiingestion.api.IngestionAnalysisCompleted;
import com.cymbalvault.aiingestion.api.IngestionConfirmed;
import com.cymbalvault.shared.domain.ConflictException;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class IngestionSessionTest {

  private static final Instant NOW = Instant.parse("2026-12-24T10:00:00Z");
  private static final UUID CYMBAL = UUID.randomUUID();

  private final IngestionSession session = IngestionSession.start(NOW);

  @Test
  void recordsWhatTheOwnerMadeOfEachSuggestion() {
    Proposal kept = proposal(ProposedField.WEIGHT_GRAMS, "1450");
    Proposal changed = proposal(ProposedField.FINISH, "Brilliant");
    Proposal refused = proposal(ProposedField.DEFECT, "CRACK");
    Proposal overlooked = proposal(ProposedField.SELLER, "Shop");
    session.startAnalysis(null, OwnerLanguage.ENGLISH);
    session.completeAnalysis(List.of(kept, changed, refused, overlooked), "Test", NOW);

    Map<UUID, String> decisions = new HashMap<>();
    decisions.put(kept.id(), "1450.0");
    decisions.put(changed.id(), "Traditional");
    decisions.put(refused.id(), null);
    session.confirm(CYMBAL, decisions, NOW);

    assertThat(session.proposals())
        .extracting(Proposal::review)
        .containsExactly(Review.ACCEPTED, Review.EDITED, Review.REJECTED, Review.PROPOSED);
    assertThat(session.proposals().get(1).value()).as("the suggestion").isEqualTo("Brilliant");
    assertThat(session.proposals().get(1).confirmedValue()).isEqualTo("Traditional");
    assertThat(session.pullEvents())
        .hasExactlyElementsOfTypes(IngestionAnalysisCompleted.class, IngestionConfirmed.class);
    assertThatThrownBy(() -> session.confirm(CYMBAL, Map.of(), NOW))
        .hasMessage("This cymbal is already registered");
  }

  @Test
  void failedAnalysisKeepsEarlierSuggestions() {
    session.startAnalysis("text", OwnerLanguage.ENGLISH);
    assertThatThrownBy(() -> session.startAnalysis("again", OwnerLanguage.ENGLISH))
        .isInstanceOf(ConflictException.class);
    assertThatThrownBy(session::requireAcceptsFiles).isInstanceOf(ConflictException.class);
    session.failAnalysis("No luck");
    assertThat(session.status()).isEqualTo(SessionStatus.OPEN);

    session.startAnalysis("text", OwnerLanguage.ENGLISH);
    session.completeAnalysis(List.of(proposal(ProposedField.SELLER, "Shop")), "Test", NOW);
    session.startAnalysis("more text", OwnerLanguage.ENGLISH);
    session.failAnalysis("No luck");
    assertThat(session.status()).isEqualTo(SessionStatus.ANALYZED);
    assertThat(session.proposals()).hasSize(1);
  }

  @Test
  void ownerNeverHasToWaitForTheAnalysis() {
    session.startAnalysis("text", OwnerLanguage.ENGLISH);
    session.confirm(CYMBAL, Map.of(), NOW);
    assertThat(session.status()).isEqualTo(SessionStatus.CONFIRMED);
    assertThatThrownBy(session::discard).isInstanceOf(ConflictException.class);
  }

  private static Proposal proposal(ProposedField field, String value) {
    return Proposal.of(field, value, Confidence.HIGH, null, "Seen").orElseThrow();
  }

  @Test
  void anyOtherLanguageIsAnsweredInEnglish() {
    assertThat(OwnerLanguage.of(Locale.forLanguageTag("es-MX"))).isEqualTo(OwnerLanguage.SPANISH);
    assertThat(OwnerLanguage.of(Locale.GERMAN)).isEqualTo(OwnerLanguage.ENGLISH);
  }
}
