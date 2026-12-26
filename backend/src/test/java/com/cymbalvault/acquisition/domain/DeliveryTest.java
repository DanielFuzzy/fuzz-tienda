package com.cymbalvault.acquisition.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cymbalvault.acquisition.domain.Delivery.Plan;
import com.cymbalvault.acquisition.domain.Delivery.Status;
import com.cymbalvault.shared.domain.RuleViolationException;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class DeliveryTest {

  private static final LocalDate THIRD = LocalDate.of(2027, 1, 3);
  private static final LocalDate SEVENTH = LocalDate.of(2027, 1, 7);

  @Test
  void aSingleDayIsTheLastOne() {
    Plan plan = new Plan(false, THIRD, null, null, " ");
    assertThat(plan.expectedFrom()).isNull();
    assertThat(plan.expectedBy()).isEqualTo(THIRD);
    assertThat(plan.trackingNumber()).isNull();
    assertThatThrownBy(() -> new Plan(false, SEVENTH, THIRD, null, null))
        .isInstanceOf(RuleViolationException.class);
  }

  @Test
  void newsReplaceOnlyWhatTheyMention() {
    Delivery delivery = following(new Plan(false, THIRD, SEVENTH, "DHL", null));
    assertThat(delivery.status()).isEqualTo(Status.ORDERED);
    Delivery sent = delivery.updated(new Plan(false, null, null, null, "JD01"));
    assertThat(sent.status()).isEqualTo(Status.SHIPPED);
    assertThat(sent.plan()).isEqualTo(new Plan(true, THIRD, SEVENTH, "DHL", "JD01"));
    Plan later = sent.updated(new Plan(false, null, SEVENTH.plusDays(2), null, null)).plan();
    assertThat(later.expectedFrom()).as("belongs to the earlier dates").isNull();
    assertThat(later.expectedBy()).isEqualTo(SEVENTH.plusDays(2));
  }

  @Test
  void arrivesOnceAndNotInTheFuture() {
    Delivery delivery = following(new Plan(true, null, null, null, null));
    assertThatThrownBy(() -> delivery.arrived(SEVENTH, THIRD))
        .isInstanceOf(RuleViolationException.class);
    Delivery here = delivery.arrived(THIRD, THIRD);
    assertThat(here.status()).isEqualTo(Status.ARRIVED);
    assertThatThrownBy(() -> here.arrived(THIRD, THIRD)).isInstanceOf(RuleViolationException.class);
    assertThatThrownBy(() -> here.updated(delivery.plan()))
        .isInstanceOf(RuleViolationException.class);
    assertThat(here.notArrived()).isEqualTo(delivery);
  }

  private static Delivery following(Plan plan) {
    return new Delivery(UUID.randomUUID(), plan, null);
  }
}
