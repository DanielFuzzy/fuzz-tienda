package com.cymbalvault.marketwatch.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cymbalvault.shared.domain.ConflictException;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class SubscriptionAndReviewTest {

  private static final Instant NOW = Instant.parse("2026-12-30T10:00:00Z");

  private static SearchSubscription subscription() {
    return SearchSubscription.create(
        UUID.randomUUID(),
        "ebay",
        "EBAY_US",
        Map.of(),
        Schedule.everyHours(2, ZoneOffset.UTC),
        SubscriptionState.ACTIVE,
        NOW);
  }

  @Test
  void isDueAtOnceThenFollowsItsSchedule() {
    SearchSubscription subscription = subscription();
    assertThat(subscription.nextRunAt()).isEqualTo(NOW);
    assertThat(subscription.queued(NOW).nextRunAt()).isEqualTo(NOW.plusSeconds(7200));
    assertThat(subscription.notConfigured(NOW).lastOutcome()).isEqualTo("NOT_CONFIGURED");
  }

  @Test
  void countsFailuresInARow() {
    SearchSubscription failed =
        subscription().finished(ExecutionStatus.FAILED, NOW).finished(ExecutionStatus.FAILED, NOW);
    assertThat(failed.consecutiveFailures()).isEqualTo(2);
    SearchSubscription recovered = failed.finished(ExecutionStatus.PARTIAL, NOW);
    assertThat(recovered.consecutiveFailures()).isZero();
    assertThat(recovered.lastSuccessAt()).isEqualTo(NOW);
  }

  @Test
  void resumesAMissedRunAtOnce() {
    SearchSubscription paused = subscription().pause(NOW);
    assertThat(paused.resume(NOW.plusSeconds(99_999)).nextRunAt())
        .isEqualTo(NOW.plusSeconds(99_999));
    SearchSubscription archived = paused.archive(NOW);
    assertThatThrownBy(() -> archived.resume(NOW)).isInstanceOf(ConflictException.class);
    assertThat(archived.restore(NOW).state()).isEqualTo(SubscriptionState.PAUSED);
  }

  @Test
  void keepsADismissedOfferDismissed() {
    Review review = Review.fresh(UUID.randomUUID(), NOW).decide(DecisionAction.DISMISS, NOW);
    assertThat(review.state()).isEqualTo(ReviewState.DISMISSED);
    assertThatThrownBy(() -> review.decide(DecisionAction.DISMISS, NOW))
        .isInstanceOf(ConflictException.class);
    assertThat(review.decide(DecisionAction.RESTORE, NOW).state()).isEqualTo(ReviewState.NEW);
  }

  @Test
  void noticesChangesOfPriceAndAvailabilityOnly() {
    Listing first = listing("180.00", Availability.AVAILABLE, "A");
    DiscoveredOffer offer =
        DiscoveredOffer.found(
            "ebay", "EBAY_US", EquipmentCategory.CYMBALS, first, UUID.randomUUID(), NOW);
    assertThat(offer.differsFrom(listing("180.0", Availability.AVAILABLE, "Other title")))
        .isFalse();
    assertThat(offer.differsFrom(listing("170.00", Availability.AVAILABLE, "A"))).isTrue();
    assertThat(offer.differsFrom(listing("180.00", Availability.ENDED, "A"))).isTrue();
    assertThat(offer.gone(NOW).availability()).isEqualTo(Availability.ENDED);
  }

  private static Listing listing(String price, Availability availability, String title) {
    return new Listing(
        "1",
        null,
        title,
        null,
        null,
        null,
        new BigDecimal(price),
        "USD",
        null,
        null,
        Set.of(),
        null,
        null,
        null,
        availability);
  }
}
