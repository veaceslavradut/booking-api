package dev.radut.booking.exception;

/** Login failed. The message is deliberately the same for an unknown email and a bad password. */
public class InvalidCredentialsException extends RuntimeException {

  public InvalidCredentialsException() {
    super("Invalid email or password");
  }
}
