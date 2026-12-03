package dev.radut.booking.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Counts requests per key in fixed one-minute windows. In memory, so a limit applies per
 * application instance; a shared store (Redis) would be the next step for several instances.
 */
final class FixedWindowRateLimiter<K> {

  private static final Duration WINDOW = Duration.ofMinutes(1);
  private static final int CLEANUP_THRESHOLD = 10_000;

  private final int limit;
  private final Clock clock;
  private final ConcurrentMap<K, Window> windows = new ConcurrentHashMap<>();
  private final AtomicReference<Instant> nextCleanup = new AtomicReference<>(Instant.MIN);

  FixedWindowRateLimiter(int limit, Clock clock) {
    this.limit = limit;
    this.clock = clock;
  }

  /** Counts one request for the key; false when this minute's limit was already used up. */
  boolean tryAcquire(K key) {
    Instant now = clock.instant();
    removeOldWindows(now);
    Window window =
        windows.compute(
            key,
            (k, current) ->
                current == null || current.isOver(now) ? new Window(now, 1) : current.next());
    return window.count() <= limit;
  }

  /**
   * Drops finished windows once the map is large, at most once per window length, so a flood of new
   * keys does not turn every request into a full scan.
   */
  private void removeOldWindows(Instant now) {
    Instant due = nextCleanup.get();
    if (windows.size() > CLEANUP_THRESHOLD
        && !now.isBefore(due)
        && nextCleanup.compareAndSet(due, now.plus(WINDOW))) {
      windows.values().removeIf(window -> window.isOver(now));
    }
  }

  int limit() {
    return limit;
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
