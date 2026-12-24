package com.cymbalvault.access;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import org.springframework.stereotype.Component;

/**
 * Limits guessing. Each address gets a few attempts, and all of them together a larger number,
 * because an attacker can have many addresses. Attempts count before the password is checked, so
 * sending many at once doesn't help. Existing sessions are not affected.
 */
@Component
class SignInAttempts {

  static final int PER_ADDRESS = 10;
  static final int ALTOGETHER = 100;
  static final Duration WINDOW = Duration.ofMinutes(15);

  private record Attempt(String address, Instant at) {}

  /** Oldest first. Refused attempts are not kept, so this never exceeds the overall limit. */
  private final Deque<Attempt> attempts = new ArrayDeque<>();

  private final Clock clock;

  SignInAttempts(Clock clock) {
    this.clock = clock;
  }

  /** Returns false when there were too many already. */
  synchronized boolean begin(String address) {
    Instant now = clock.instant();
    while (!attempts.isEmpty() && !attempts.peekFirst().at().plus(WINDOW).isAfter(now)) {
      attempts.removeFirst();
    }
    long same = attempts.stream().filter(each -> each.address().equals(address)).count();
    if (same >= PER_ADDRESS || attempts.size() >= ALTOGETHER) {
      return false;
    }
    attempts.addLast(new Attempt(address, now));
    return true;
  }

  synchronized void succeeded(String address) {
    attempts.removeIf(each -> each.address().equals(address));
  }
}
