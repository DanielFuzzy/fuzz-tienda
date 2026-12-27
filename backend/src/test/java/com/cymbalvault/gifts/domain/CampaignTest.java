package com.cymbalvault.gifts.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cymbalvault.shared.domain.ConflictException;
import com.cymbalvault.shared.domain.RuleViolationException;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class CampaignTest {

  private static final Instant START = Instant.parse("2026-12-01T12:00:00Z");
  private static final Instant END = START.plus(Duration.ofDays(10));
  private static final Instant DURING = START.plus(Duration.ofDays(1));
  private static final Stock FULL = new Stock(5, 0, 0);

  private final Campaign draft = Campaign.draft(details(Figure.PICK, 5), START);

  @Test
  void theStageFollowsFromTheDecisionTheTimeAndTheStock() {
    assertThat(draft.stage(DURING, FULL)).isEqualTo(Stage.DRAFT);
    Campaign active = draft.resume(START);
    assertThat(active.stage(START.minusMillis(1), FULL)).isEqualTo(Stage.SCHEDULED);
    assertThat(active.stage(START, FULL)).isEqualTo(Stage.ACTIVE);
    assertThat(active.stage(END.minusMillis(1), FULL)).isEqualTo(Stage.ACTIVE);
    assertThat(active.stage(END, FULL)).isEqualTo(Stage.EXPIRED);
    assertThat(active.stage(DURING, new Stock(5, 2, 3))).isEqualTo(Stage.EXHAUSTED);
    assertThat(active.pause(DURING).stage(DURING, FULL)).isEqualTo(Stage.PAUSED);
    assertThat(active.pause(DURING).stage(END, FULL)).isEqualTo(Stage.EXPIRED);
  }

  @Test
  void theQuantityNeverFallsBelowWhatIsTaken() {
    Stock taken = new Stock(5, 2, 1);
    assertThat(draft.edit(details(Figure.PICK, 3), taken, DURING).details().totalQuantity())
        .isEqualTo(3);
    assertThatThrownBy(() -> draft.edit(details(Figure.PICK, 2), taken, DURING))
        .isInstanceOf(ConflictException.class)
        .hasMessage("3 pieces are already reserved or delivered");
  }

  @Test
  void anOwnPictureIsNeededBeforeVisitorsSeeIt() {
    Campaign own = Campaign.draft(details(Figure.OWN, 5), START);
    assertThatThrownBy(() -> own.resume(START)).isInstanceOf(RuleViolationException.class);
    assertThat(own.show(UUID.randomUUID(), START).resume(START).state())
        .isEqualTo(Campaign.State.ACTIVE);
  }

  @Test
  void aClaimIsHeldConfirmedAndDelivered() {
    Claim held = Claim.hold(draft.id(), "FUZZ-ABCDE", "someone", Duration.ofHours(48), START);
    Instant late = START.plus(Duration.ofHours(48));
    assertThat(held.promised(late.minusMillis(1))).isTrue();
    assertThat(held.promised(late)).isFalse();
    assertThatThrownBy(() -> held.deliver(START)).isInstanceOf(ConflictException.class);

    // Somebody who writes too late still gets one, unless the last one is gone.
    assertThat(held.confirm(FULL, late).promised(late.plus(Duration.ofDays(90)))).isTrue();
    assertThatThrownBy(() -> held.confirm(new Stock(5, 5, 0), late))
        .isInstanceOf(ConflictException.class);
    assertThat(held.confirm(new Stock(5, 5, 0), START).state()).isEqualTo(Claim.State.CONFIRMED);

    Claim delivered = held.confirm(FULL, START).deliver(START);
    assertThatThrownBy(() -> delivered.release(START)).isInstanceOf(ConflictException.class);
  }

  @Test
  void refusesWhatCannotBe() {
    assertThatThrownBy(() -> new Placement(3, 1, 0.5, 1, 0))
        .isInstanceOf(RuleViolationException.class);
    assertThatThrownBy(() -> new Placement(1, 1, Double.NaN, 1, 0))
        .isInstanceOf(RuleViolationException.class);
    assertThatThrownBy(() -> details(Figure.PICK, 0)).isInstanceOf(RuleViolationException.class);
  }

  private static GiftDetails details(Figure figure, int quantity) {
    return new GiftDetails(
        "Pick", null, null, figure, quantity, START, END, 48, new Placement(1, 4, 0.5, 1, 0));
  }
}
