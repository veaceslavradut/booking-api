package dev.radut.booking.exception;

/** The request clashes with the current state, e.g. a duplicate name. Mapped to 409. */
public class ConflictException extends RuntimeException {

  public ConflictException(String message) {
    super(message);
  }

  public ConflictException(String message, Throwable cause) {
    super(message, cause);
  }
}
