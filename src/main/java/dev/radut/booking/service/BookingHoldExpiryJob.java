package dev.radut.booking.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Releases the slots of bookings that were never paid. Each booking is cancelled in its own
 * transaction with an optimistic version check, so running the job on several instances at once
 * only skips the bookings another instance (or a payment) changed first.
 */
@Component
public class BookingHoldExpiryJob {

  private static final Logger LOG = LoggerFactory.getLogger(BookingHoldExpiryJob.class);

  private final BookingService bookingService;

  public BookingHoldExpiryJob(BookingService bookingService) {
    this.bookingService = bookingService;
  }

  @Scheduled(
      fixedDelayString = "${app.payments.hold-check-interval:PT1M}",
      initialDelayString = "${app.payments.hold-check-interval:PT1M}")
  public void releaseExpiredHolds() {
    int released = bookingService.releaseExpiredHolds();
    if (released > 0) {
      LOG.info("Cancelled {} unpaid booking(s) whose hold expired", released);
    }
  }
}
