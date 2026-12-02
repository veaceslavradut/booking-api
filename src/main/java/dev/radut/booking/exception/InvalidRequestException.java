package dev.radut.booking.exception;

/** A well-formed request that breaks a business rule bean validation cannot express. 400. */
public class InvalidRequestException extends RuntimeException {

  public InvalidRequestException(String message) {
    super(message);
  }

  public InvalidRequestException(String message, Throwable cause) {
    super(message, cause);
  }
}
