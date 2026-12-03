package dev.radut.booking.service;

import dev.radut.booking.domain.Booking;
import dev.radut.booking.domain.BookingStatus;
import dev.radut.booking.domain.Payment;
import dev.radut.booking.domain.PaymentProvider;
import dev.radut.booking.domain.PaymentStatus;
import dev.radut.booking.dto.CheckoutResponse;
import dev.radut.booking.exception.ConflictException;
import dev.radut.booking.exception.ResourceNotFoundException;
import dev.radut.booking.payment.FakePaymentGateway;
import dev.radut.booking.payment.PaymentGateway;
import dev.radut.booking.payment.PaymentGateway.CheckoutRequest;
import dev.radut.booking.payment.PaymentGateway.CheckoutSession;
import dev.radut.booking.payment.PaymentGateway.PaymentEvent;
import dev.radut.booking.repository.BookingRepository;
import dev.radut.booking.repository.PaymentRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Paying for bookings. A booking becomes {@code CONFIRMED} only when the provider reports the
 * payment: through the Stripe webhook, or through the fake checkout endpoint in the demo.
 *
 * <p>Provider calls happen inside the database transaction, which keeps the code simple at the cost
 * of holding a connection during the call (the Stripe client uses short timeouts). If the
 * transaction then fails, the worst case is an unused checkout page that expires on its own, or a
 * refund that is repeated on retry; the gateway treats "already refunded" as success.
 */
@Service
@Transactional(readOnly = true)
public class PaymentService {

  /** Stripe requires a checkout session to stay valid for at least 30 minutes. */
  static final Duration CHECKOUT_LIFETIME = Duration.ofMinutes(31);

  /** A payment made just before the page expires may be reported a little later. */
  static final Duration WEBHOOK_GRACE = Duration.ofMinutes(5);

  /** An open checkout page is reused only if it stays valid long enough to finish paying. */
  private static final Duration MIN_REMAINING = Duration.ofMinutes(5);

  private static final String ONE_SUCCESS_PER_BOOKING = "uq_payments_booking_succeeded";

  private static final Logger LOG = LoggerFactory.getLogger(PaymentService.class);

  private final PaymentRepository paymentRepository;
  private final BookingRepository bookingRepository;
  private final PaymentGateway gateway;
  private final Clock clock;
  private final ApplicationEventPublisher events;

  public PaymentService(
      PaymentRepository paymentRepository,
      BookingRepository bookingRepository,
      PaymentGateway gateway,
      Clock clock,
      ApplicationEventPublisher events) {
    this.paymentRepository = paymentRepository;
    this.bookingRepository = bookingRepository;
    this.gateway = gateway;
    this.clock = clock;
    this.events = events;
  }

  public boolean webhooksEnabled() {
    return gateway.provider() == PaymentProvider.STRIPE;
  }

  /**
   * Opens a checkout page for the customer's unpaid booking, or returns the one already open. The
   * slot stays held for as long as the page is valid.
   *
   * @throws ResourceNotFoundException if the booking does not exist or is someone else's
   * @throws ConflictException if the booking is not awaiting payment or its hold has expired
   */
  @Transactional
  public CheckoutResponse startCheckout(long bookingId, long customerId) {
    Booking booking =
        bookingRepository
            .findForCheckoutById(bookingId)
            .filter(b -> b.getCustomer().getId().equals(customerId))
            .orElseThrow(() -> new ResourceNotFoundException("Booking", bookingId));
    if (booking.getStatus() != BookingStatus.PENDING_PAYMENT) {
      throw new ConflictException(
          "Only a booking awaiting payment can be paid; this one is " + booking.getStatus());
    }
    Instant now = clock.instant();
    if (booking.isHoldExpired(now)) {
      throw new ConflictException("The hold on this slot has expired; please book again");
    }

    List<Payment> pending =
        paymentRepository.findByBookingIdAndStatusOrderByIdDesc(bookingId, PaymentStatus.PENDING);
    Optional<Payment> reusable =
        pending.stream().filter(payment -> payment.isOpen(now.plus(MIN_REMAINING))).findFirst();
    if (reusable.isPresent()) {
      return toResponse(reusable.get());
    }
    // A page about to expire is closed first, so the customer cannot pay on two pages.
    pending.forEach(this::closeCheckout);

    Instant expiresAt = now.plus(CHECKOUT_LIFETIME);
    CheckoutSession session =
        gateway.createCheckout(
            new CheckoutRequest(
                bookingId,
                booking.getService().getName()
                    + " with "
                    + booking.getStaff().getUser().getFullName(),
                booking.getPrice(),
                booking.getCurrency(),
                booking.getCustomer().getEmail(),
                expiresAt,
                "checkout-" + bookingId + "-" + expiresAt.getEpochSecond()));
    Payment payment =
        paymentRepository.save(
            new Payment(
                booking,
                gateway.provider(),
                session.sessionId(),
                session.url(),
                booking.getPrice(),
                booking.getCurrency(),
                expiresAt));
    booking.extendHold(expiresAt.plus(WEBHOOK_GRACE));
    return toResponse(payment);
  }

  /**
   * Applies a provider webhook. Unknown sessions and repeated events are acknowledged without
   * effect, because providers deliver events at least once.
   *
   * @throws dev.radut.booking.payment.InvalidWebhookException if the signature is invalid
   */
  @Transactional
  public void handleWebhook(String payload, String signatureHeader) {
    if (!webhooksEnabled()) {
      throw new ResourceNotFoundException("Payment webhook", "(Stripe is not configured)");
    }
    PaymentEvent event = gateway.parseWebhook(payload, signatureHeader);
    switch (event.type()) {
      case COMPLETED -> markPaid(event.sessionId(), event.providerPaymentId());
      case FAILED -> close(event.sessionId(), PaymentStatus.FAILED);
      case EXPIRED -> close(event.sessionId(), PaymentStatus.EXPIRED);
      default -> LOG.debug("Ignoring a payment event that needs no action");
    }
    try {
      paymentRepository.flush();
    } catch (DataIntegrityViolationException e) {
      // Two checkouts of one booking were paid at the same moment; the retry refunds one of them.
      if (ConstraintViolations.violates(e, ONE_SUCCESS_PER_BOOKING)) {
        throw new ConflictException("Another payment for this booking is being processed", e);
      }
      throw e;
    }
  }

  /**
   * The fake provider's checkout page: the customer "pays" by calling this endpoint.
   *
   * @throws ResourceNotFoundException if Stripe is active, or the session is unknown or someone
   *     else's
   * @throws ConflictException if the checkout page has expired
   */
  @Transactional
  public CheckoutResponse completeFakeCheckout(String sessionId, long customerId) {
    Payment payment =
        Optional.of(gateway.provider())
            .filter(provider -> provider == PaymentProvider.FAKE)
            .flatMap(
                provider ->
                    paymentRepository.findByProviderAndProviderSessionId(provider, sessionId))
            .filter(p -> p.getBooking().getCustomer().getId().equals(customerId))
            .orElseThrow(() -> new ResourceNotFoundException("Checkout session", sessionId));
    boolean alreadyPaid =
        payment.getStatus() == PaymentStatus.SUCCEEDED
            || payment.getStatus() == PaymentStatus.REFUNDED;
    if (!alreadyPaid && !payment.isOpen(clock.instant())) {
      throw new ConflictException("This checkout page is closed; start a new checkout");
    }
    markPaid(payment, FakePaymentGateway.paymentIdFor(sessionId));
    return toResponse(payment);
  }

  /**
   * Refunds the successful payment of a booking that is being cancelled. Joins the caller's
   * transaction, so a failed refund also keeps the booking as it was.
   */
  @Transactional
  public void refundForCancellation(Booking booking) {
    paymentRepository
        .findByBookingIdAndStatusOrderByIdDesc(booking.getId(), PaymentStatus.SUCCEEDED)
        .forEach(this::refund);
  }

  /**
   * Closes the open checkout pages of a booking that is being cancelled, so the customer cannot pay
   * for it any more. Joins the caller's transaction.
   */
  @Transactional
  public void closeOpenCheckouts(Booking booking) {
    paymentRepository
        .findByBookingIdAndStatusOrderByIdDesc(booking.getId(), PaymentStatus.PENDING)
        .forEach(this::closeCheckout);
  }

  private void closeCheckout(Payment payment) {
    gateway.expireCheckout(payment.getProviderSessionId());
    payment.close(PaymentStatus.EXPIRED);
  }

  private void markPaid(String sessionId, String providerPaymentId) {
    paymentRepository
        .findByProviderAndProviderSessionId(gateway.provider(), sessionId)
        .ifPresentOrElse(
            payment -> markPaid(payment, providerPaymentId),
            () -> LOG.warn("Payment for unknown checkout session {} ignored", sessionId));
  }

  /**
   * Confirms the booking. If the booking can no longer be confirmed (its hold ran out, or another
   * checkout already paid for it), the money goes back to the customer.
   */
  private void markPaid(Payment payment, String providerPaymentId) {
    if (payment.getStatus() == PaymentStatus.SUCCEEDED
        || payment.getStatus() == PaymentStatus.REFUNDED) {
      return;
    }
    payment.succeed(providerPaymentId, clock.instant());
    Booking booking = payment.getBooking();
    if (booking.getStatus() == BookingStatus.PENDING_PAYMENT) {
      booking.confirm(providerPaymentId);
      events.publishEvent(new BookingConfirmedEvent(booking.getId()));
      return;
    }
    LOG.warn(
        "Booking {} is {} but payment {} arrived; refunding",
        booking.getId(),
        booking.getStatus(),
        payment.getId());
    refund(payment);
    events.publishEvent(new UnusedPaymentRefundedEvent(booking.getId()));
  }

  private void close(String sessionId, PaymentStatus outcome) {
    paymentRepository
        .findByProviderAndProviderSessionId(gateway.provider(), sessionId)
        .ifPresent(payment -> payment.close(outcome));
  }

  private void refund(Payment payment) {
    gateway.refund(payment.getProviderPaymentId(), "refund-payment-" + payment.getId());
    payment.refund(clock.instant());
  }

  private static CheckoutResponse toResponse(Payment payment) {
    return new CheckoutResponse(
        payment.getId(),
        payment.getBooking().getId(),
        payment.getProvider(),
        payment.getStatus(),
        payment.getAmount(),
        payment.getCurrency(),
        payment.getCheckoutUrl(),
        payment.getExpiresAt());
  }
}
