package dev.radut.booking.domain;

/** Who processed a payment. */
public enum PaymentProvider {
  /** Stripe Checkout in test mode, when Stripe keys are configured. */
  STRIPE,
  /** Built-in simulation, so the demo runs without any payment account. */
  FAKE
}
