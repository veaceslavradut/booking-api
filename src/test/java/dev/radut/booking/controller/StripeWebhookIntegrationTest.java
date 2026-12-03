package dev.radut.booking.controller;

import static dev.radut.booking.controller.ServiceOfferingIntegrationTest.idOf;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.verify;

import com.stripe.Stripe;
import dev.radut.booking.domain.Booking;
import dev.radut.booking.domain.Payment;
import dev.radut.booking.domain.PaymentProvider;
import dev.radut.booking.payment.PaymentGateway;
import dev.radut.booking.payment.StripeSignatures;
import dev.radut.booking.repository.BookingRepository;
import dev.radut.booking.repository.PaymentRepository;
import dev.radut.booking.service.BookingService;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * The Stripe webhook with Stripe enabled. Creating a real checkout session needs network access to
 * Stripe, so the payment row is stored directly, as {@code POST /api/bookings/{id}/payment} would.
 */
@TestPropertySource(
    properties = {
      "app.payments.stripe.secret-key=sk_test_not_used_in_tests",
      "app.payments.stripe.webhook-secret=" + StripeWebhookIntegrationTest.WEBHOOK_SECRET
    })
class StripeWebhookIntegrationTest extends AbstractBookingIntegrationTest {

  static final String WEBHOOK_SECRET = "whsec_integration_test";

  @Autowired private BookingRepository bookingRepository;
  @Autowired private PaymentRepository paymentRepository;
  @Autowired private BookingService bookingService;
  @Autowired private JdbcTemplate jdbcTemplate;

  /** The real gateway verifies signatures; only calls that would reach Stripe are stubbed. */
  @MockitoSpyBean private PaymentGateway gateway;

  private void givenOpenCheckout(long bookingId, String sessionId) {
    Booking booking = bookingRepository.findById(bookingId).orElseThrow();
    paymentRepository.save(
        new Payment(
            booking,
            PaymentProvider.STRIPE,
            sessionId,
            "https://checkout.stripe.com/c/pay/" + sessionId,
            new BigDecimal("30.00"),
            "eur",
            Instant.now().plus(Duration.ofMinutes(31))));
  }

  private MvcTestResult webhook(String payload, String signature) {
    return mvc.post()
        .uri("/api/payments/webhook")
        .header("Stripe-Signature", signature)
        .contentType(MediaType.APPLICATION_JSON)
        .content(payload)
        .exchange();
  }

  private static String completed(String sessionId) {
    return """
        {"id":"evt_1","object":"event","api_version":"%s","type":"checkout.session.completed",\
        "data":{"object":{"id":"%s","object":"checkout.session",\
        "payment_intent":"pi_123","payment_status":"paid"}}}"""
        .formatted(Stripe.API_VERSION, sessionId);
  }

  @Test
  void shouldConfirmBooking_whenSignedCompletedEventArrives() {
    // given
    long bookingId = idOf(book(customer, at("09:00")));
    givenOpenCheckout(bookingId, "cs_test_a");
    String payload = completed("cs_test_a");

    // when
    MvcTestResult response = webhook(payload, StripeSignatures.sign(payload, WEBHOOK_SECRET));
    MvcTestResult redelivered = webhook(payload, StripeSignatures.sign(payload, WEBHOOK_SECRET));

    // then
    assertThat(response).hasStatusOk();
    assertThat(redelivered).hasStatusOk();
    assertThat(getBooking(customer, bookingId))
        .bodyJson()
        .extractingPath("$.status")
        .isEqualTo("CONFIRMED");
  }

  @Test
  void shouldRejectEvent_withInvalidSignature() {
    // given
    long bookingId = idOf(book(customer, at("09:00")));
    givenOpenCheckout(bookingId, "cs_test_b");
    String payload = completed("cs_test_b");

    // when
    MvcTestResult forged = webhook(payload, StripeSignatures.sign(payload, "whsec_x"));
    MvcTestResult unsigned =
        mvc.post()
            .uri("/api/payments/webhook")
            .contentType(MediaType.APPLICATION_JSON)
            .content(payload)
            .exchange();

    // then
    assertThat(forged).hasStatus(HttpStatus.BAD_REQUEST);
    assertThat(unsigned).hasStatus(HttpStatus.BAD_REQUEST);
    assertThat(getBooking(customer, bookingId))
        .bodyJson()
        .extractingPath("$.status")
        .isEqualTo("PENDING_PAYMENT");
  }

  @Test
  void shouldDisableFakeCheckout_whenStripeIsConfigured() {
    // when
    MvcTestResult response = post(customer, "/api/payments/fake/fake_cs_1/complete");

    // then
    assertThat(response).hasStatus(HttpStatus.NOT_FOUND);
  }

  @Test
  void shouldRefundLatePayment_whenHoldWasReleasedFirst() {
    // given: the hold ran out and the job cancelled the booking before Stripe reported the payment
    long bookingId = idOf(book(customer, at("09:00")));
    givenOpenCheckout(bookingId, "cs_test_c");
    jdbcTemplate.update(
        "UPDATE bookings SET hold_expires_at = now() - INTERVAL '1 minute' WHERE id = ?",
        bookingId);
    bookingService.releaseExpiredHolds();
    doNothing().when(gateway).refund(anyString(), anyString());
    String payload = completed("cs_test_c");

    // when
    MvcTestResult response = webhook(payload, StripeSignatures.sign(payload, WEBHOOK_SECRET));

    // then
    assertThat(response).hasStatusOk();
    verify(gateway).refund("pi_123", "refund-payment-" + paymentIdOf(bookingId));
    assertThat(
            jdbcTemplate.queryForObject(
                "SELECT status FROM payments WHERE booking_id = ?", String.class, bookingId))
        .isEqualTo("REFUNDED");
    assertThat(getBooking(customer, bookingId))
        .bodyJson()
        .extractingPath("$.status")
        .isEqualTo("CANCELLED");
  }

  @Test
  void shouldRejectMalformedPayload_withBadRequestInsteadOfServerError() {
    // when
    MvcTestResult response =
        webhook("{not json", StripeSignatures.sign("{not json", WEBHOOK_SECRET));

    // then
    assertThat(response).hasStatus(HttpStatus.BAD_REQUEST);
  }

  private long paymentIdOf(long bookingId) {
    return jdbcTemplate.queryForObject(
        "SELECT id FROM payments WHERE booking_id = ?", Long.class, bookingId);
  }
}
