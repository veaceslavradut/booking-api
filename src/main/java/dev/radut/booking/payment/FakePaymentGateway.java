package dev.radut.booking.payment;

import dev.radut.booking.domain.PaymentProvider;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Simulates a provider when no Stripe keys are configured, so the whole booking flow can be tried
 * locally. The "checkout page" is an API call: {@code POST} to the checkout URL as the customer.
 */
public class FakePaymentGateway implements PaymentGateway {

  private static final Logger LOG = LoggerFactory.getLogger(FakePaymentGateway.class);

  private final String publicBaseUrl;

  public FakePaymentGateway(String publicBaseUrl) {
    this.publicBaseUrl = publicBaseUrl;
  }

  @Override
  public PaymentProvider provider() {
    return PaymentProvider.FAKE;
  }

  @Override
  public CheckoutSession createCheckout(CheckoutRequest request) {
    String sessionId = "fake_cs_" + UUID.randomUUID();
    return new CheckoutSession(
        sessionId, publicBaseUrl + "/api/payments/fake/" + sessionId + "/complete");
  }

  @Override
  public void expireCheckout(String sessionId) {
    // Nothing to close: a fake checkout is only a database row.
  }

  @Override
  public PaymentEvent parseWebhook(String payload, String signatureHeader) {
    throw new UnsupportedOperationException("The fake payment provider has no webhooks");
  }

  @Override
  public void refund(String providerPaymentId, String idempotencyKey) {
    LOG.info("Fake refund of payment {}", providerPaymentId);
  }

  /** The payment id the fake provider reports for a completed checkout. */
  public static String paymentIdFor(String sessionId) {
    return sessionId.replaceFirst("^fake_cs_", "fake_pi_");
  }
}
