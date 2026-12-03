package dev.radut.booking.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import dev.radut.booking.config.AssistantProperties;
import dev.radut.booking.exception.TooManyRequestsException;
import java.time.Clock;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class AssistantRateLimiterTest {

  private static final Instant NOW = Instant.parse("2026-12-02T10:00:00Z");

  private final Clock clock = mock(Clock.class);
  private final AssistantRateLimiter limiter =
      new AssistantRateLimiter(new AssistantProperties(2, 3), clock);

  @Test
  void shouldRejectThirdRequest_withinOneMinute() {
    // given
    when(clock.instant()).thenReturn(NOW);
    limiter.acquire(1L);
    limiter.acquire(1L);

    // when / then
    assertThatThrownBy(() -> limiter.acquire(1L))
        .isInstanceOf(TooManyRequestsException.class)
        .hasMessage("Too many assistant requests; at most 2 per minute");
  }

  @Test
  void shouldCountEachUserSeparately_andStartOverAfterAMinute() {
    // given
    when(clock.instant()).thenReturn(NOW);
    limiter.acquire(1L);
    limiter.acquire(1L);

    // when / then
    assertThatCode(() -> limiter.acquire(2L)).doesNotThrowAnyException();
    when(clock.instant()).thenReturn(NOW.plusSeconds(60));
    assertThatCode(() -> limiter.acquire(1L)).doesNotThrowAnyException();
  }

  @Test
  void shouldShareAiBudgetAcrossUsers_andRefillAfterAMinute() {
    // given
    when(clock.instant()).thenReturn(NOW);

    // when / then
    assertThat(limiter.tryAcquireAiCall()).isTrue();
    assertThat(limiter.tryAcquireAiCall()).isTrue();
    assertThat(limiter.tryAcquireAiCall()).isTrue();
    assertThat(limiter.tryAcquireAiCall()).isFalse();
    when(clock.instant()).thenReturn(NOW.plusSeconds(60));
    assertThat(limiter.tryAcquireAiCall()).isTrue();
  }
}
