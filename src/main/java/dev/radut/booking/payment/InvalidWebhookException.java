package dev.radut.booking.payment;

/** A webhook call with a wrong signature or an unreadable payload. Mapped to 400. */
public class InvalidWebhookException extends RuntimeException {

  public InvalidWebhookException(String message, Throwable cause) {
    super(message, cause);
  }
}
