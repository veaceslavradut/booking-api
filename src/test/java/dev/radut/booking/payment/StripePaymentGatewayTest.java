package dev.radut.booking.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.stripe.Stripe;
import com.stripe.StripeClient;
import dev.radut.booking.payment.PaymentGateway.PaymentEvent;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

/** Webhook handling with real Stripe signatures; no network access is needed. */
class StripePaymentGatewayTest {

  static final String WEBHOOK_SECRET = "whsec_test_secret";

  private final StripePaymentGateway gateway =
      new StripePaymentGateway(
          new StripeClient("sk_test_unused"), WEBHOOK_SECRET, "http://localhost:8080");

  static String event(String type, String apiVersion, String paymentStatus) {
    return """
        {"id":"evt_1","object":"event","api_version":"%s","type":"%s",\
        "data":{"object":{"id":"cs_test_1","object":"checkout.session",\
        "payment_intent":"pi_1","payment_status":"%s"}}}"""
        .formatted(apiVersion, type, paymentStatus);
  }

  @Test
  void shouldReportCompletedPayment_whenSessionIsPaid() {
    // given
    String payload = event("checkout.session.completed", Stripe.API_VERSION, "paid");

    // when
    PaymentEvent event =
        gateway.parseWebhook(payload, StripeSignatures.sign(payload, WEBHOOK_SECRET));

    // then
    assertThat(event).isEqualTo(new PaymentEvent(PaymentEvent.Type.COMPLETED, "cs_test_1", "pi_1"));
  }

  @Test
  void shouldReadSession_whenWebhookUsesAnotherApiVersion() {
    // given
    String payload = event("checkout.session.completed", "2020-08-27", "paid");

    // when
    PaymentEvent event =
        gateway.parseWebhook(payload, StripeSignatures.sign(payload, WEBHOOK_SECRET));

    // then
    assertThat(event.type()).isEqualTo(PaymentEvent.Type.COMPLETED);
    assertThat(event.providerPaymentId()).isEqualTo("pi_1");
  }

  @Test
  void shouldWaitForAsyncEvent_whenCompletedSessionIsNotPaidYet() {
    // given: e.g. a bank debit that settles days later
    String payload = event("checkout.session.completed", Stripe.API_VERSION, "unpaid");

    // when
    PaymentEvent event =
        gateway.parseWebhook(payload, StripeSignatures.sign(payload, WEBHOOK_SECRET));

    // then
    assertThat(event.type()).isEqualTo(PaymentEvent.Type.IGNORED);
  }

  @Test
  void shouldTranslateAsyncAndExpiryEvents() {
    String succeeded =
        event("checkout.session.async_payment_succeeded", Stripe.API_VERSION, "paid");
    String failed = event("checkout.session.async_payment_failed", Stripe.API_VERSION, "unpaid");
    String expired = event("checkout.session.expired", Stripe.API_VERSION, "unpaid");
    String other = event("customer.created", Stripe.API_VERSION, "unpaid");

    assertThat(
            gateway
                .parseWebhook(succeeded, StripeSignatures.sign(succeeded, WEBHOOK_SECRET))
                .type())
        .isEqualTo(PaymentEvent.Type.COMPLETED);
    assertThat(gateway.parseWebhook(failed, StripeSignatures.sign(failed, WEBHOOK_SECRET)))
        .isEqualTo(new PaymentEvent(PaymentEvent.Type.FAILED, "cs_test_1", null));
    assertThat(gateway.parseWebhook(expired, StripeSignatures.sign(expired, WEBHOOK_SECRET)))
        .isEqualTo(new PaymentEvent(PaymentEvent.Type.EXPIRED, "cs_test_1", null));
    assertThat(gateway.parseWebhook(other, StripeSignatures.sign(other, WEBHOOK_SECRET)).type())
        .isEqualTo(PaymentEvent.Type.IGNORED);
  }

  @Test
  void shouldRejectWrongSignature() {
    // given
    String payload = event("checkout.session.completed", Stripe.API_VERSION, "paid");
    String forged = StripeSignatures.sign(payload, "whsec_someone_else");

    // when / then
    assertThatThrownBy(() -> gateway.parseWebhook(payload, forged))
        .isInstanceOf(InvalidWebhookException.class);
  }

  @Test
  void shouldConvertAmountsToCents() {
    assertThat(StripePaymentGateway.minorUnits(new BigDecimal("30.00"))).isEqualTo(3000L);
    assertThat(StripePaymentGateway.minorUnits(new BigDecimal("15.5"))).isEqualTo(1550L);
    assertThatThrownBy(() -> StripePaymentGateway.minorUnits(new BigDecimal("1.005")))
        .isInstanceOf(ArithmeticException.class);
  }
}
