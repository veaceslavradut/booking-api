package dev.radut.booking.exception;

/** Registration attempted with an email that already belongs to an account. */
public class EmailAlreadyRegisteredException extends ConflictException {

  private static final String MESSAGE = "An account with this email already exists";

  public EmailAlreadyRegisteredException() {
    super(MESSAGE);
  }

  public EmailAlreadyRegisteredException(Throwable cause) {
    super(MESSAGE, cause);
  }
}
