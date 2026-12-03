package dev.radut.booking.service;

import dev.radut.booking.config.AssistantProperties;
import dev.radut.booking.exception.TooManyRequestsException;
import java.time.Clock;
import org.springframework.stereotype.Component;

/**
 * Limits for the assistant, whose requests may call a paid AI API: a per-user request limit, and a
 * budget of AI calls per minute shared by all users, so many accounts cannot multiply the cost.
 */
@Component
public class AssistantRateLimiter {

  /** The AI budget is one bucket for everybody, so it uses a single key. */
  private static final String ALL_USERS = "all";

  private final FixedWindowRateLimiter<Long> requests;
  private final FixedWindowRateLimiter<String> aiCalls;

  public AssistantRateLimiter(AssistantProperties properties, Clock clock) {
    this.requests = new FixedWindowRateLimiter<>(properties.requestsPerMinute(), clock);
    this.aiCalls = new FixedWindowRateLimiter<>(properties.aiRequestsPerMinute(), clock);
  }

  /**
   * @throws TooManyRequestsException if the user has used up this minute's requests
   */
  public void acquire(long userId) {
    if (!requests.tryAcquire(userId)) {
      throw new TooManyRequestsException(
          "Too many assistant requests; at most " + requests.limit() + " per minute");
    }
  }

  /** Counts one AI call; false once this minute's shared budget is spent (use the rules then). */
  public boolean tryAcquireAiCall() {
    return aiCalls.tryAcquire(ALL_USERS);
  }
}
