package dev.radut.booking.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.radut.booking.domain.Booking;
import dev.radut.booking.domain.BookingStatus;
import dev.radut.booking.domain.Payment;
import dev.radut.booking.domain.PaymentProvider;
import dev.radut.booking.domain.PaymentStatus;
import dev.radut.booking.domain.Role;
import dev.radut.booking.domain.ServiceOffering;
import dev.radut.booking.domain.StaffMember;
import dev.radut.booking.domain.User;
import dev.radut.booking.exception.ConflictException;
import dev.radut.booking.exception.ResourceNotFoundException;
import dev.radut.booking.payment.PaymentGateway;
import dev.radut.booking.payment.PaymentGateway.CheckoutRequest;
import dev.radut.booking.payment.PaymentGateway.CheckoutSession;
import dev.radut.booking.payment.PaymentGateway.PaymentEvent;
import dev.radut.booking.payment.PaymentProviderException;
import dev.radut.booking.repository.BookingRepository;
import dev.radut.booking.repository.PaymentRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class PaymentServiceTest {

  private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");
  private static final long CUSTOMER_ID = 10L;
  private static final long BOOKING_ID = 100L;
  private static final String SESSION = "cs_test_1";

  @Mock private PaymentRepository paymentRepository;
  @Mock private BookingRepository bookingRepository;
  @Mock private PaymentGateway gateway;
  @Mock private ApplicationEventPublisher events;

  private PaymentService paymentService;
  private Booking booking;

  @BeforeEach
  void setUp() {
    paymentService =
        new PaymentService(
            paymentRepository,
            bookingRepository,
            gateway,
            Clock.fixed(NOW, ZoneOffset.UTC),
            events);
    lenient().when(gateway.provider()).thenReturn(PaymentProvider.STRIPE);

    var customer = new User("cora@example.com", "{bcrypt}hash", "Cora", Role.CUSTOMER);
    ReflectionTestUtils.setField(customer, "id", CUSTOMER_ID);
    var anna = new StaffMember(new User("anna@example.com", "{bcrypt}hash", "Anna", Role.STAFF));
    var haircut = new ServiceOffering("Haircut", null, 45, new BigDecimal("30.00"));
    Instant start = Instant.parse("2026-12-07T07:00:00Z");
    booking =
        new Booking(
            customer,
            anna,
            haircut,
            start,
            start.plus(Duration.ofMinutes(45)),
            new BigDecimal("30.00"),
            "eur",
            NOW.plus(Duration.ofMinutes(15)));
    ReflectionTestUtils.setField(booking, "id", BOOKING_ID);
  }

  private Payment payment(Instant expiresAt) {
    var payment =
        new Payment(
            booking,
            PaymentProvider.STRIPE,
            SESSION,
            "https://checkout.stripe.com/c/pay/cs_test_1",
            new BigDecimal("30.00"),
            "eur",
            expiresAt);
    ReflectionTestUtils.setField(payment, "id", 7L);
    return payment;
  }

  private void givenBooking() {
    when(bookingRepository.findForCheckoutById(BOOKING_ID)).thenReturn(Optional.of(booking));
  }

  private void givenWebhook(PaymentEvent event) {
    when(gateway.parseWebhook("{}", "sig")).thenReturn(event);
  }

  private void givenPayment(Payment payment) {
    when(paymentRepository.findByProviderAndProviderSessionId(PaymentProvider.STRIPE, SESSION))
        .thenReturn(Optional.of(payment));
  }

  @Test
  void shouldOpenCheckout_andHoldTheSlotWhileItIsValid() {
    // given
    givenBooking();
    when(gateway.createCheckout(any()))
        .thenReturn(new CheckoutSession(SESSION, "https://checkout.stripe.com/x"));
    when(paymentRepository.save(any(Payment.class)))
        .thenAnswer(
            call -> {
              Payment saved = call.getArgument(0);
              ReflectionTestUtils.setField(saved, "id", 7L);
              return saved;
            });
    var request = ArgumentCaptor.forClass(CheckoutRequest.class);

    // when
    var response = paymentService.startCheckout(BOOKING_ID, CUSTOMER_ID);

    // then
    verify(gateway).createCheckout(request.capture());
    assertThat(request.getValue().amount()).isEqualByComparingTo("30.00");
    assertThat(request.getValue().currency()).isEqualTo("eur");
    assertThat(request.getValue().description()).isEqualTo("Haircut with Anna");
    assertThat(request.getValue().customerEmail()).isEqualTo("cora@example.com");
    assertThat(request.getValue().expiresAt()).isEqualTo(NOW.plus(Duration.ofMinutes(31)));
    assertThat(response.checkoutUrl()).isEqualTo("https://checkout.stripe.com/x");
    assertThat(response.status()).isEqualTo(PaymentStatus.PENDING);
    assertThat(booking.getHoldExpiresAt()).isEqualTo(NOW.plus(Duration.ofMinutes(36)));
  }

  @Test
  void shouldReuseCheckoutThatIsStillOpen() {
    // given
    givenBooking();
    when(paymentRepository.findByBookingIdAndStatusOrderByIdDesc(BOOKING_ID, PaymentStatus.PENDING))
        .thenReturn(List.of(payment(NOW.plus(Duration.ofMinutes(20)))));

    // when
    var response = paymentService.startCheckout(BOOKING_ID, CUSTOMER_ID);

    // then
    assertThat(response.paymentId()).isEqualTo(7L);
    verify(gateway, never()).createCheckout(any());
  }

  @Test
  void shouldHideOtherCustomersBooking_whenStartingCheckout() {
    // given
    givenBooking();

    // when / then
    assertThatThrownBy(() -> paymentService.startCheckout(BOOKING_ID, 99L))
        .isInstanceOf(ResourceNotFoundException.class);
  }

  @Test
  void shouldRefuseCheckout_whenBookingIsNotAwaitingPayment() {
    // given
    booking.confirm("pi_1");
    givenBooking();

    // when / then
    assertThatThrownBy(() -> paymentService.startCheckout(BOOKING_ID, CUSTOMER_ID))
        .isInstanceOf(ConflictException.class)
        .hasMessageEndingWith("CONFIRMED");
  }

  @Test
  void shouldRefuseCheckout_whenHoldHasExpired() {
    // given
    ReflectionTestUtils.setField(booking, "holdExpiresAt", NOW.minusSeconds(1));
    givenBooking();

    // when / then
    assertThatThrownBy(() -> paymentService.startCheckout(BOOKING_ID, CUSTOMER_ID))
        .isInstanceOf(ConflictException.class)
        .hasMessageContaining("expired");
  }

  @Test
  void shouldConfirmBooking_whenProviderReportsPayment() {
    // given
    Payment payment = payment(NOW.plus(Duration.ofMinutes(30)));
    givenWebhook(new PaymentEvent(PaymentEvent.Type.COMPLETED, SESSION, "pi_1"));
    givenPayment(payment);

    // when
    paymentService.handleWebhook("{}", "sig");

    // then
    assertThat(payment.getStatus()).isEqualTo(PaymentStatus.SUCCEEDED);
    assertThat(payment.getPaidAt()).isEqualTo(NOW);
    assertThat(booking.getStatus()).isEqualTo(BookingStatus.CONFIRMED);
    assertThat(booking.getPaymentId()).isEqualTo("pi_1");
    assertThat(booking.getHoldExpiresAt()).isNull();
    verify(events).publishEvent(new BookingConfirmedEvent(BOOKING_ID));
  }

  @Test
  void shouldIgnoreRepeatedPaymentEvents() {
    // given
    Payment payment = payment(NOW.plus(Duration.ofMinutes(30)));
    payment.succeed("pi_1", NOW);
    booking.confirm("pi_1");
    givenWebhook(new PaymentEvent(PaymentEvent.Type.COMPLETED, SESSION, "pi_1"));
    givenPayment(payment);

    // when
    paymentService.handleWebhook("{}", "sig");

    // then
    verify(gateway, never()).refund(anyString(), anyString());
    assertThat(booking.getStatus()).isEqualTo(BookingStatus.CONFIRMED);
  }

  @Test
  void shouldRefund_whenPaymentArrivesForCancelledBooking() {
    // given: the hold ran out and the booking was cancelled just before the payment came in
    Payment payment = payment(NOW.plus(Duration.ofMinutes(30)));
    booking.cancel(NOW);
    givenWebhook(new PaymentEvent(PaymentEvent.Type.COMPLETED, SESSION, "pi_1"));
    givenPayment(payment);

    // when
    paymentService.handleWebhook("{}", "sig");

    // then
    verify(gateway).refund("pi_1", "refund-payment-7");
    assertThat(payment.getStatus()).isEqualTo(PaymentStatus.REFUNDED);
    assertThat(booking.getStatus()).isEqualTo(BookingStatus.CANCELLED);
  }

  @Test
  void shouldIgnorePaymentForUnknownSession() {
    // given
    givenWebhook(new PaymentEvent(PaymentEvent.Type.COMPLETED, "cs_other", "pi_9"));
    when(paymentRepository.findByProviderAndProviderSessionId(PaymentProvider.STRIPE, "cs_other"))
        .thenReturn(Optional.empty());

    // when / then: no exception, so the provider stops retrying
    paymentService.handleWebhook("{}", "sig");
  }

  @Test
  void shouldMarkPaymentExpired_andLeaveBookingToTheHoldJob() {
    // given
    Payment payment = payment(NOW);
    givenWebhook(new PaymentEvent(PaymentEvent.Type.EXPIRED, SESSION, null));
    givenPayment(payment);

    // when
    paymentService.handleWebhook("{}", "sig");

    // then
    assertThat(payment.getStatus()).isEqualTo(PaymentStatus.EXPIRED);
    assertThat(booking.getStatus()).isEqualTo(BookingStatus.PENDING_PAYMENT);
  }

  @Test
  void shouldMarkPaymentFailed() {
    // given
    Payment payment = payment(NOW);
    givenWebhook(new PaymentEvent(PaymentEvent.Type.FAILED, SESSION, null));
    givenPayment(payment);

    // when
    paymentService.handleWebhook("{}", "sig");

    // then
    assertThat(payment.getStatus()).isEqualTo(PaymentStatus.FAILED);
  }

  @Test
  void shouldDoNothing_forIgnoredEvents() {
    // given
    givenWebhook(PaymentEvent.ignored());

    // when
    paymentService.handleWebhook("{}", "sig");

    // then
    verify(paymentRepository, never()).findByProviderAndProviderSessionId(any(), any());
  }

  @Test
  void shouldRefundSuccessfulPayments_forCancellation() {
    // given
    Payment payment = payment(NOW);
    payment.succeed("pi_1", NOW);
    when(paymentRepository.findByBookingIdAndStatusOrderByIdDesc(
            BOOKING_ID, PaymentStatus.SUCCEEDED))
        .thenReturn(List.of(payment));

    // when
    paymentService.refundForCancellation(booking);

    // then
    verify(gateway).refund("pi_1", "refund-payment-7");
    assertThat(payment.getStatus()).isEqualTo(PaymentStatus.REFUNDED);
    assertThat(payment.getRefundedAt()).isEqualTo(NOW);
  }

  @Test
  void shouldRejectFakeCheckout_whenStripeIsActive() {
    assertThatThrownBy(() -> paymentService.completeFakeCheckout("fake_cs_1", CUSTOMER_ID))
        .isInstanceOf(ResourceNotFoundException.class);
    assertThat(paymentService.webhooksEnabled()).isTrue();
  }

  @Test
  void shouldCompleteFakeCheckout_forItsCustomer() {
    // given
    when(gateway.provider()).thenReturn(PaymentProvider.FAKE);
    Payment payment = payment(NOW.plus(Duration.ofMinutes(30)));
    when(paymentRepository.findByProviderAndProviderSessionId(PaymentProvider.FAKE, "fake_cs_1"))
        .thenReturn(Optional.of(payment));

    // when
    var response = paymentService.completeFakeCheckout("fake_cs_1", CUSTOMER_ID);

    // then
    assertThat(response.status()).isEqualTo(PaymentStatus.SUCCEEDED);
    assertThat(booking.getStatus()).isEqualTo(BookingStatus.CONFIRMED);
    assertThat(booking.getPaymentId()).isEqualTo("fake_pi_1");
    assertThat(paymentService.webhooksEnabled()).isFalse();
  }

  @Test
  void shouldRejectExpiredFakeCheckout() {
    // given
    when(gateway.provider()).thenReturn(PaymentProvider.FAKE);
    when(paymentRepository.findByProviderAndProviderSessionId(PaymentProvider.FAKE, "fake_cs_1"))
        .thenReturn(Optional.of(payment(NOW.minusSeconds(1))));

    // when / then
    assertThatThrownBy(() -> paymentService.completeFakeCheckout("fake_cs_1", CUSTOMER_ID))
        .isInstanceOf(ConflictException.class);
  }

  @Test
  void shouldCloseCheckoutAboutToExpire_beforeOpeningNewOne() {
    // given: the open page has only 2 minutes left
    givenBooking();
    Payment stale = payment(NOW.plus(Duration.ofMinutes(2)));
    when(paymentRepository.findByBookingIdAndStatusOrderByIdDesc(BOOKING_ID, PaymentStatus.PENDING))
        .thenReturn(List.of(stale));
    when(gateway.createCheckout(any())).thenReturn(new CheckoutSession("cs_test_2", "https://x"));
    when(paymentRepository.save(any(Payment.class)))
        .thenAnswer(
            call -> {
              Payment saved = call.getArgument(0);
              ReflectionTestUtils.setField(saved, "id", 8L);
              return saved;
            });

    // when
    paymentService.startCheckout(BOOKING_ID, CUSTOMER_ID);

    // then
    verify(gateway).expireCheckout(SESSION);
    assertThat(stale.getStatus()).isEqualTo(PaymentStatus.EXPIRED);
  }

  @Test
  void shouldCloseOpenCheckouts_whenBookingIsCancelled() {
    // given
    Payment open = payment(NOW.plus(Duration.ofMinutes(20)));
    when(paymentRepository.findByBookingIdAndStatusOrderByIdDesc(BOOKING_ID, PaymentStatus.PENDING))
        .thenReturn(List.of(open));

    // when
    paymentService.closeOpenCheckouts(booking);

    // then
    verify(gateway).expireCheckout(SESSION);
    assertThat(open.getStatus()).isEqualTo(PaymentStatus.EXPIRED);
  }

  @Test
  void shouldRefundSecondPayment_whenBookingIsAlreadyConfirmed() {
    // given: another checkout of the same booking was paid first
    booking.confirm("pi_first");
    Payment second = payment(NOW.plus(Duration.ofMinutes(30)));
    givenWebhook(new PaymentEvent(PaymentEvent.Type.COMPLETED, SESSION, "pi_second"));
    givenPayment(second);

    // when
    paymentService.handleWebhook("{}", "sig");

    // then
    verify(gateway).refund("pi_second", "refund-payment-7");
    assertThat(second.getStatus()).isEqualTo(PaymentStatus.REFUNDED);
    assertThat(booking.getPaymentId()).isEqualTo("pi_first");
    verify(events).publishEvent(new UnusedPaymentRefundedEvent(BOOKING_ID));
    verify(events, never()).publishEvent(any(BookingConfirmedEvent.class));
  }

  @Test
  void shouldPropagateRefundFailure_soTheWebhookIsRetried() {
    // given
    Payment payment = payment(NOW.plus(Duration.ofMinutes(30)));
    booking.cancel(NOW);
    givenWebhook(new PaymentEvent(PaymentEvent.Type.COMPLETED, SESSION, "pi_1"));
    givenPayment(payment);
    doThrow(new PaymentProviderException("Stripe is down", null))
        .when(gateway)
        .refund("pi_1", "refund-payment-7");

    // when / then
    assertThatThrownBy(() -> paymentService.handleWebhook("{}", "sig"))
        .isInstanceOf(PaymentProviderException.class);
  }

  @Test
  void shouldReportMissingWebhook_whenStripeIsNotConfigured() {
    // given
    when(gateway.provider()).thenReturn(PaymentProvider.FAKE);

    // when / then
    assertThatThrownBy(() -> paymentService.handleWebhook("{}", "sig"))
        .isInstanceOf(ResourceNotFoundException.class);
    verify(gateway, never()).parseWebhook(anyString(), anyString());
  }
}
