package com.cymbalvault.marketwatch.domain;

import com.cymbalvault.shared.domain.RuleViolationException;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;

/**
 * When a subscription runs: every few hours, or once a day at a time of its own zone. Never more
 * often than once an hour.
 *
 * @param hours for {@link Kind#EVERY_HOURS}, 1 to 23
 * @param at for {@link Kind#DAILY}
 */
public record Schedule(Kind kind, Integer hours, LocalTime at, ZoneId zone) {

  public enum Kind {
    EVERY_HOURS,
    DAILY
  }

  public Schedule {
    if (kind == null) {
      throw new RuleViolationException("scout_schedule_required", "Choose how often to search");
    }
    if (zone == null) {
      throw new RuleViolationException("scout_zone_required", "Choose a time zone");
    }
    if (kind == Kind.EVERY_HOURS) {
      if (hours == null || hours < 1 || hours > 23) {
        throw new RuleViolationException(
            "scout_schedule_hours", "Search every 1 to 23 hours, or once a day");
      }
      at = null;
    } else {
      if (at == null) {
        throw new RuleViolationException("scout_schedule_time", "Choose the time of the day");
      }
      at = at.truncatedTo(ChronoUnit.MINUTES);
      hours = null;
    }
  }

  public static Schedule everyHours(int hours, ZoneId zone) {
    return new Schedule(Kind.EVERY_HOURS, hours, null, zone);
  }

  public static Schedule daily(LocalTime at, ZoneId zone) {
    return new Schedule(Kind.DAILY, null, at, zone);
  }

  public static ZoneId zone(String id) {
    try {
      return ZoneId.of(id);
    } catch (DateTimeException | NullPointerException _) {
      throw new RuleViolationException("scout_zone_unknown", "Unknown time zone " + id);
    }
  }

  /** The first moment after the given one. */
  public Instant next(Instant after) {
    if (kind == Kind.EVERY_HOURS) {
      return after.plus(hours, ChronoUnit.HOURS).truncatedTo(ChronoUnit.MINUTES);
    }
    ZonedDateTime local = after.atZone(zone);
    ZonedDateTime candidate = local.with(at).truncatedTo(ChronoUnit.MINUTES);
    if (!candidate.toInstant().isAfter(after)) {
      candidate = candidate.plusDays(1).with(at);
    }
    return candidate.toInstant();
  }
}
