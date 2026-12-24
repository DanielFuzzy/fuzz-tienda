package com.cymbalvault.identity.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cymbalvault.identity.api.QrLabelAssigned;
import com.cymbalvault.identity.api.QrLabelRegistered;
import com.cymbalvault.identity.api.QrLabelReleased;
import com.cymbalvault.shared.domain.DomainException;
import java.time.Instant;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class QrLabelTest {

  private static final Instant NOW = Instant.parse("2026-03-10T20:00:00Z");
  private static final VaultAddress VAULT = new VaultAddress("https://vault.test");
  private static final UUID CYMBAL = UUID.randomUUID();

  @Test
  void generatedLabelPointsToTheVaultWithoutRevealingItsId() {
    QrLabel label = QrLabel.generate(VAULT, NOW);

    assertThat(label.payload().text())
        .isEqualTo("https://vault.test/q/" + label.publicCode().value())
        .doesNotContain(label.id().toString());
    assertThat(label.status()).isEqualTo(QrStatus.AVAILABLE);
    assertThat(label.pullEvents()).hasExactlyElementsOfTypes(QrLabelRegistered.class);
  }

  @Test
  void codesAreNotRepeated() {
    assertThat(Stream.generate(PublicCode::random).limit(1_000).distinct()).hasSize(1_000);
  }

  @Test
  void preprintedPayloadIsKeptExactly() {
    QrLabel label = QrLabel.preprinted(new QrPayload(" ABC-1 "), VAULT, NOW);

    assertThat(label.payload().text()).isEqualTo(" ABC-1 ");
    assertThat(label.payload().lookupKey())
        .hasSize(64)
        .isNotEqualTo(new QrPayload("ABC-1").lookupKey());
    assertThat(label.publicCode()).isNull();
  }

  @ParameterizedTest
  @ValueSource(strings = {"https://vault.test/q/forged", "HTTPS://VAULT.TEST/Q/forged"})
  void codeThatImitatesTheVaultIsRejected(String text) {
    assertCode("unknown_vault_label", () -> QrLabel.preprinted(new QrPayload(text), VAULT, NOW));
  }

  @ParameterizedTest
  @ValueSource(strings = {"", "a\0b"})
  void unusablePayloadIsRejected(String text) {
    assertThatThrownBy(() -> new QrPayload(text)).isInstanceOf(DomainException.class);
  }

  @Test
  void assignedLabelIdentifiesOneCymbalUntilReleased() {
    QrLabel label = available();
    label.assignTo(CYMBAL, NOW);
    label.assignTo(CYMBAL, NOW);
    assertThat(label.pullEvents()).hasExactlyElementsOfTypes(QrLabelAssigned.class);
    assertCode("label_already_assigned", () -> label.assignTo(UUID.randomUUID(), NOW));

    label.unassign(NOW);
    assertThat(label.status()).isEqualTo(QrStatus.AVAILABLE);
    assertThat(label.cymbalId()).isNull();
    assertThat(label.pullEvents()).hasExactlyElementsOfTypes(QrLabelReleased.class);
    assertCode("label_not_assigned", () -> label.unassign(NOW));
  }

  @Test
  void lostLabelReleasesItsCymbalAndCanBeFound() {
    QrLabel label = available();
    label.assignTo(CYMBAL, NOW);
    label.markLost(NOW);

    assertThat(label.cymbalId()).isNull();
    assertCode("label_not_available", () -> label.assignTo(CYMBAL, NOW));
    assertCode("label_not_in_use", () -> label.markLost(NOW));

    label.markFound(NOW);
    label.assignTo(CYMBAL, NOW);
    assertThat(label.status()).isEqualTo(QrStatus.ASSIGNED);
    assertCode("label_not_lost", () -> label.markFound(NOW));
  }

  @Test
  void retirementIsFinal() {
    QrLabel label = available();
    label.retire(NOW);

    assertCode("label_not_available", () -> label.assignTo(CYMBAL, NOW));
    assertCode("label_not_in_use", () -> label.markLost(NOW));
    assertCode("label_not_lost", () -> label.markFound(NOW));
    assertCode("label_retired", () -> label.retire(NOW));
  }

  private static QrLabel available() {
    QrLabel label = QrLabel.generate(VAULT, NOW);
    label.pullEvents();
    return label;
  }

  private static void assertCode(String code, Runnable action) {
    assertThatThrownBy(action::run)
        .isInstanceOfSatisfying(
            DomainException.class, exception -> assertThat(exception.code()).isEqualTo(code));
  }
}
