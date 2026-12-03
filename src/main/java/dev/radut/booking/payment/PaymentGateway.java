package dev.radut.booking.payment;

import dev.radut.booking.domain.PaymentProvider;
import java.math.BigDecimal;
import java.time.Instant;

/**
 * The boundary to a payment provider. The rest of the application only talks to this interface, so
 * Stripe and the fake provider are interchangeable and the business logic is testable offline.
 */
public interface PaymentGateway {

  PaymentProvider provider();

  /**
   * Opens a hosted checkout page for one booking.
   *
   * @throws PaymentProviderException if the provider is unreachable or rejects the request
   */
  CheckoutSession createCheckout(CheckoutRequest request);

  /**
   * Closes a checkout page so it no longer accepts a payment. A page that is already closed is not
   * an error.
   *
   * @throws PaymentProviderException if the provider is unreachable
   */
  void expireCheckout(String sessionId);

  /**
   * Verifies the signature of a webhook call and translates its event.
   *
   * @throws InvalidWebhookException if the signature or payload is invalid
   * @throws UnsupportedOperationException if the provider has no webhooks
   */
  PaymentEvent parseWebhook(String payload, String signatureHeader);

  /**
   * Refunds a payment in full. Refunding an already refunded payment is not an error, so a retry
   * after a failed database commit is safe even when the idempotency key has expired.
   *
   * @throws PaymentProviderException if the provider is unreachable or rejects the refund
   */
  void refund(String providerPaymentId, String idempotencyKey);

  /**
   * @param description what the customer sees on the checkout page, e.g. "Haircut with Anna"
   * @param idempotencyKey repeated requests with the same key create only one session
   */
  record CheckoutRequest(
      long bookingId,
      String description,
      BigDecimal amount,
      String currency,
      String customerEmail,
      Instant expiresAt,
      String idempotencyKey) {}

  record CheckoutSession(String sessionId, String url) {}

  /**
   * @param sessionId the checkout session the event is about; {@code null} for ignored events
   * @param providerPaymentId set for {@link Type#COMPLETED}
   */
  record PaymentEvent(Type type, String sessionId, String providerPaymentId) {

    public enum Type {
      COMPLETED,
      FAILED,
      EXPIRED,
      /** An event this application does not act on; it is acknowledged and dropped. */
      IGNORED
    }

    public static PaymentEvent ignored() {
      return new PaymentEvent(Type.IGNORED, null, null);
    }
  }
}
