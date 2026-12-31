package com.cymbalvault.access;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class SignInLimitTest {

  private Instant now = Instant.parse("2026-12-24T10:00:00Z");
  private final SignInAttempts attempts =
      new SignInAttempts(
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
          });
  private final SignInLimitFilter filter = new SignInLimitFilter(attempts, "X-Real-IP");

  @Test
  void refusesAnAddressAfterTenFailuresUntilTheWindowHasPassed() throws Exception {
    for (int i = 0; i < SignInAttempts.PER_ADDRESS; i++) {
      assertThat(signIn("1.1.1.1", 401).getStatus()).isEqualTo(401);
    }
    MockHttpServletResponse refused = signIn("1.1.1.1", 204);
    assertThat(refused.getStatus()).isEqualTo(429);
    assertThat(refused.getContentAsString()).contains("too_many_attempts");
    assertThat(signIn("2.2.2.2", 204).getStatus()).as("somebody else").isEqualTo(204);

    now = now.plus(SignInAttempts.WINDOW);
    assertThat(signIn("1.1.1.1", 204).getStatus()).isEqualTo(204);
  }

  @Test
  void successStartsTheCountAgain() throws Exception {
    for (int round = 0; round < 3; round++) {
      for (int i = 0; i < SignInAttempts.PER_ADDRESS - 1; i++) {
        signIn("1.1.1.1", 401);
      }
      assertThat(signIn("1.1.1.1", 204).getStatus()).isEqualTo(204);
    }
  }

  @Test
  void manyAddressesTogetherAreLimitedToo() throws Exception {
    for (int i = 0; i < SignInAttempts.ALTOGETHER; i++) {
      now = now.plus(Duration.ofSeconds(1));
      assertThat(signIn("10.0.0." + i, 401).getStatus()).isEqualTo(401);
    }
    assertThat(signIn("3.3.3.3", 401).getStatus()).isEqualTo(429);
  }

  @Test
  void signUpAndGoogleCountTooButOtherAddressesDoNot() throws Exception {
    for (int i = 0; i < SignInAttempts.PER_ADDRESS / 2; i++) {
      assertThat(call("/api/auth/signup", "1.1.1.1", 409).getStatus()).isEqualTo(409);
      assertThat(call("/api/auth/google", "1.1.1.1", 401).getStatus()).isEqualTo(401);
    }
    assertThat(signIn("1.1.1.1", 204).getStatus()).isEqualTo(429);
    for (int i = 0; i < SignInAttempts.PER_ADDRESS * 2; i++) {
      assertThat(call("/api/cymbals", "1.1.1.1", 200).getStatus()).isEqualTo(200);
    }
  }

  @Test
  void askingForALinkToSetAPasswordAlwaysCounts() throws Exception {
    for (int i = 0; i < SignInAttempts.PER_ADDRESS; i++) {
      assertThat(call("/api/auth/password/forgot", "1.1.1.1", 200).getStatus()).isEqualTo(200);
    }
    assertThat(call("/api/auth/password/forgot", "1.1.1.1", 200).getStatus()).isEqualTo(429);
    for (int i = 0; i < SignInAttempts.PER_ADDRESS; i++) {
      call("/api/auth/password/reset", "2.2.2.2", 404);
    }
    assertThat(call("/api/me/password", "2.2.2.2", 204).getStatus()).isEqualTo(429);
  }

  private MockHttpServletResponse signIn(String address, int outcome) throws Exception {
    return call("/api/auth/login", address, outcome);
  }

  private MockHttpServletResponse call(String path, String address, int outcome) throws Exception {
    MockHttpServletRequest request = new MockHttpServletRequest("POST", path);
    request.setServletPath(path);
    request.addHeader("X-Real-IP", address);
    MockHttpServletResponse response = new MockHttpServletResponse();
    filter.doFilter(
        request, response, (_, answer) -> ((MockHttpServletResponse) answer).setStatus(outcome));
    return response;
  }
}
