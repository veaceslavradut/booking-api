package dev.radut.booking.domain;

/** Lifecycle of one checkout attempt. */
public enum PaymentStatus {
  /** The checkout page is open and waits for the customer. */
  PENDING,
  SUCCEEDED,
  /** The payment method was declined, e.g. a failed bank transfer. */
  FAILED,
  /** The checkout page expired without a payment. */
  EXPIRED,
  REFUNDED
}
