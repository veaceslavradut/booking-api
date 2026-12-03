package dev.radut.booking.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Periodic booking housekeeping. Both tasks are safe to run on several instances at once: expired
 * holds are cancelled one booking per transaction with an optimistic version check, and completion
 * is a single conditional update.
 */
@Component
public class BookingMaintenanceJob {

  private static final Logger LOG = LoggerFactory.getLogger(BookingMaintenanceJob.class);

  private final BookingService bookingService;

  public BookingMaintenanceJob(BookingService bookingService) {
    this.bookingService = bookingService;
  }

  /** Releases the slots of bookings that were never paid. */
  @Scheduled(
      fixedDelayString = "${app.payments.hold-check-interval:PT1M}",
      initialDelayString = "${app.payments.hold-check-interval:PT1M}")
  public void releaseExpiredHolds() {
    int released = bookingService.releaseExpiredHolds();
    if (released > 0) {
      LOG.info("Cancelled {} unpaid booking(s) whose hold expired", released);
    }
  }

  /** Marks paid bookings whose appointment has ended as completed. */
  @Scheduled(
      fixedDelayString = "${app.payments.hold-check-interval:PT1M}",
      initialDelayString = "${app.payments.hold-check-interval:PT1M}")
  public void completeFinishedBookings() {
    int completed = bookingService.completeFinishedBookings();
    if (completed > 0) {
      LOG.info("Marked {} finished booking(s) as completed", completed);
    }
  }
}
