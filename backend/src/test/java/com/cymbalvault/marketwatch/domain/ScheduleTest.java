package com.cymbalvault.marketwatch.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cymbalvault.shared.domain.RuleViolationException;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import org.junit.jupiter.api.Test;

class ScheduleTest {

  private static final ZoneId MAZATLAN = ZoneId.of("America/Mazatlan");

  @Test
  void runsEveryFewHoursFromTheLastTime() {
    Schedule schedule = Schedule.everyHours(3, MAZATLAN);
    assertThat(schedule.next(Instant.parse("2026-12-30T10:15:42Z")))
        .isEqualTo(Instant.parse("2026-12-30T13:15:00Z"));
  }

  @Test
  void runsDailyAtTheTimeOfItsZone() {
    Schedule schedule = Schedule.daily(LocalTime.of(8, 0), MAZATLAN);
    // 08:00 in Mazatlán is 15:00 UTC.
    assertThat(schedule.next(Instant.parse("2026-12-30T10:00:00Z")))
        .isEqualTo(Instant.parse("2026-12-30T15:00:00Z"));
    assertThat(schedule.next(Instant.parse("2026-12-30T15:00:00Z")))
        .isEqualTo(Instant.parse("2026-12-31T15:00:00Z"));
  }

  @Test
  void neverRunsMoreOftenThanHourly() {
    assertThatThrownBy(() -> Schedule.everyHours(0, MAZATLAN))
        .isInstanceOf(RuleViolationException.class);
    assertThatThrownBy(() -> Schedule.everyHours(24, MAZATLAN))
        .isInstanceOf(RuleViolationException.class);
    assertThatThrownBy(() -> Schedule.zone("Nowhere/City"))
        .isInstanceOf(RuleViolationException.class);
  }
}
