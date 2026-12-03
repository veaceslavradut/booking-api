package dev.radut.booking.service;

import dev.radut.booking.config.AuthProperties;
import dev.radut.booking.exception.TooManyRequestsException;
import java.time.Clock;
import org.springframework.stereotype.Component;

/**
 * Limits login and registration attempts per client address. Both hash a password with BCrypt, so
 * the limit slows down password guessing and keeps the endpoints from being used to burn CPU.
 */
@Component
public class AuthRateLimiter {

  private final FixedWindowRateLimiter<String> attempts;

  public AuthRateLimiter(AuthProperties properties, Clock clock) {
    this.attempts = new FixedWindowRateLimiter<>(properties.requestsPerMinute(), clock);
  }

  /**
   * @param clientAddress the caller's IP address
   * @throws TooManyRequestsException if this address has used up this minute's attempts
   */
  public void acquire(String clientAddress) {
    if (!attempts.tryAcquire(clientAddress)) {
      throw new TooManyRequestsException(
          "Too many login or registration attempts; try again in a minute");
    }
  }
}
