package dev.radut.booking.service;

import dev.radut.booking.exception.TooManyRequestsException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * A fixed one-minute window per user for the assistant, whose requests may call a paid AI API. In
 * memory, so the limit applies per application instance; a shared store (Redis) would be the next
 * step for a multi-instance deployment.
 */
@Component
public class AssistantRateLimiter {

  private static final Duration WINDOW = Duration.ofMinutes(1);
  private static final int CLEANUP_THRESHOLD = 10_000;

  private final int limit;
  private final Clock clock;
  private final ConcurrentMap<Long, Window> windows = new ConcurrentHashMap<>();

  public AssistantRateLimiter(
      @Value("${app.assistant.requests-per-minute:10}") int limit, Clock clock) {
    this.limit = limit;
    this.clock = clock;
  }

  /**
   * @throws TooManyRequestsException if the user has used up this minute's requests
   */
  public void acquire(long userId) {
    Instant now = clock.instant();
    if (windows.size() > CLEANUP_THRESHOLD) {
      windows.values().removeIf(window -> window.isOver(now));
    }
    Window window =
        windows.compute(
            userId,
            (id, current) ->
                current == null || current.isOver(now) ? new Window(now, 1) : current.next());
    if (window.count() > limit) {
      throw new TooManyRequestsException(
          "Too many assistant requests; at most " + limit + " per minute");
    }
  }

  private record Window(Instant start, int count) {

    boolean isOver(Instant now) {
      return !now.isBefore(start.plus(WINDOW));
    }

    Window next() {
      return new Window(start, count + 1);
    }
  }
}
