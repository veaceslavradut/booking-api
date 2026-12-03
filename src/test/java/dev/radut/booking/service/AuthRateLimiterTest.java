package dev.radut.booking.service;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import dev.radut.booking.config.AuthProperties;
import dev.radut.booking.exception.TooManyRequestsException;
import java.time.Clock;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class AuthRateLimiterTest {

  private static final Instant NOW = Instant.parse("2026-12-02T10:00:00Z");

  private final Clock clock = mock(Clock.class);
  private final AuthRateLimiter limiter = new AuthRateLimiter(new AuthProperties(1), clock);

  @Test
  void shouldRejectSecondAttempt_fromSameAddressWithinOneMinute() {
    // given
    when(clock.instant()).thenReturn(NOW);
    limiter.acquire("203.0.113.7");

    // when / then
    assertThatThrownBy(() -> limiter.acquire("203.0.113.7"))
        .isInstanceOf(TooManyRequestsException.class)
        .hasMessage("Too many login or registration attempts; try again in a minute");
    assertThatCode(() -> limiter.acquire("198.51.100.1")).doesNotThrowAnyException();
  }
}
