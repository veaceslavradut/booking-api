package dev.radut.booking.exception;

/** The caller exceeded a rate limit. Mapped to 429. */
public class TooManyRequestsException extends RuntimeException {

  public TooManyRequestsException(String message) {
    super(message);
  }
}
