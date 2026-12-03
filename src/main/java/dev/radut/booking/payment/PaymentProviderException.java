package dev.radut.booking.payment;

/** The payment provider failed or refused a request. Mapped to 502 Bad Gateway. */
public class PaymentProviderException extends RuntimeException {

  public PaymentProviderException(String message, Throwable cause) {
    super(message, cause);
  }
}
