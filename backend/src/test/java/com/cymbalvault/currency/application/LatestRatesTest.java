package com.cymbalvault.currency.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.cymbalvault.currency.api.CurrentRates.Converted;
import com.cymbalvault.currency.api.ExchangeRates.Rate;
import com.cymbalvault.shared.domain.Money;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class LatestRatesTest {

  private static final LocalDate TODAY = LocalDate.of(2026, 12, 26);
  private static final LocalDate FRIDAY = LocalDate.of(2026, 12, 24);
  private static final Money DOLLARS = new Money(new BigDecimal("250"), "USD");

  private final AtomicInteger asked = new AtomicInteger();
  private volatile Instant now = Instant.parse("2026-12-26T12:00:00Z");
  private volatile boolean down;
  private volatile LocalDate rateDate = FRIDAY;

  private final Clock clock =
      new Clock() {
        @Override
        public ZoneId getZone() {
          return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
          return this;
        }

        @Override
        public Instant instant() {
          return now;
        }
      };

  private final LatestRates rates =
      new LatestRates(
          (from, to, day) -> {
            assertThat(day).isEqualTo(TODAY);
            asked.incrementAndGet();
            if (down) {
              throw new IllegalStateException("down");
            }
            return from.equals("ARS")
                ? Optional.empty()
                : Optional.of(
                    new Rate(
                        new BigDecimal(to.equals("MXN") ? "18.3456" : "0.0545"), rateDate, "test"));
          },
          clock);

  @Test
  void convertsAtTheCurrentRate() {
    assertThat(rates.convert(DOLLARS, "MXN"))
        .contains(new Converted(new Money(new BigDecimal("4586.40"), "MXN"), FRIDAY));
    assertThat(rates.convert(new Money(new BigDecimal("2500"), "MXN"), "USD"))
        .contains(new Converted(new Money(new BigDecimal("136.25"), "USD"), FRIDAY));
    assertThat(rates.convert(new Money(new BigDecimal("100"), "ARS"), "MXN")).isEmpty();
  }

  @Test
  void asksOnceForManyVisitors() {
    rates.convert(DOLLARS, "MXN");
    rates.convert(DOLLARS, "MXN");
    assertThat(asked).hasValue(1);
  }

  @Test
  void leavesThePriceAloneWithoutACurrentRate() {
    rateDate = TODAY.minusDays(30);
    assertThat(rates.convert(DOLLARS, "MXN")).isEmpty();
  }

  @Test
  void keepsTheLastRateWhileTheServiceIsDown() throws Exception {
    rates.convert(DOLLARS, "MXN");
    down = true;
    now = now.plus(Duration.ofHours(2));
    assertThat(rates.convert(DOLLARS, "MXN")).isPresent();
    for (int i = 0; i < 100 && asked.get() < 2; i++) {
      Thread.sleep(20);
    }
    Thread.sleep(50);
    assertThat(rates.convert(DOLLARS, "MXN")).isPresent();
    // It is not asked again with every visitor.
    assertThat(asked).hasValue(2);
  }

  @Test
  void doesNotLetVisitorsWaitForASlowService() {
    CountDownLatch never = new CountDownLatch(1);
    LatestRates slow =
        new LatestRates(
            (from, to, day) -> {
              try {
                never.await();
              } catch (InterruptedException _) {
                Thread.currentThread().interrupt();
              }
              return Optional.empty();
            },
            clock);
    long start = System.nanoTime();
    assertThat(slow.convert(DOLLARS, "MXN")).isEmpty();
    assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(10));
    never.countDown();
  }
}
