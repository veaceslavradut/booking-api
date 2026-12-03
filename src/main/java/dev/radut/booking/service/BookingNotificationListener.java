package dev.radut.booking.service;

import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Sends booking emails after the change is committed: a rolled-back cancellation never produces an
 * email, and the request does not wait for the SMTP server.
 */
@Component
public class BookingNotificationListener {

  private final NotificationService notificationService;

  public BookingNotificationListener(NotificationService notificationService) {
    this.notificationService = notificationService;
  }

  @Async
  @TransactionalEventListener
  public void onConfirmed(BookingConfirmedEvent event) {
    notificationService.bookingConfirmed(event.bookingId());
  }

  @Async
  @TransactionalEventListener
  public void onCancelled(BookingCancelledEvent event) {
    notificationService.bookingCancelled(event);
  }

  @Async
  @TransactionalEventListener
  public void onUnusedPaymentRefunded(UnusedPaymentRefundedEvent event) {
    notificationService.unusedPaymentRefunded(event.bookingId());
  }
}
