package dev.radut.booking.service;

import dev.radut.booking.config.BusinessProperties;
import dev.radut.booking.config.NotificationProperties;
import dev.radut.booking.domain.Booking;
import dev.radut.booking.domain.User;
import dev.radut.booking.repository.BookingRepository;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Plain-text booking emails to the customer and the staff member.
 *
 * <p>Delivery is best effort by design: a failure is logged and never affects the booking, and an
 * email whose event was still queued when the application stopped is not sent (there is no outbox).
 * The booking is read in a short read-only transaction; the SMTP exchange happens after it, so a
 * slow mail server never holds a database connection.
 */
@Service
public class NotificationService {

  private static final Logger LOG = LoggerFactory.getLogger(NotificationService.class);
  private static final DateTimeFormatter DAY =
      DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy", Locale.ENGLISH);
  private static final DateTimeFormatter TIME =
      DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH);
  private static final DateTimeFormatter SHORT =
      DateTimeFormatter.ofPattern("EEE d MMM 'at' HH:mm", Locale.ENGLISH);

  private final BookingRepository bookingRepository;
  private final JavaMailSender mailSender;
  private final TransactionTemplate readOnly;
  private final String from;
  private final ZoneId zone;

  public NotificationService(
      BookingRepository bookingRepository,
      JavaMailSender mailSender,
      PlatformTransactionManager transactionManager,
      NotificationProperties notifications,
      BusinessProperties business) {
    this.bookingRepository = bookingRepository;
    this.mailSender = mailSender;
    this.readOnly = new TransactionTemplate(transactionManager);
    this.readOnly.setReadOnly(true);
    this.from = notifications.from();
    this.zone = business.timeZone();
  }

  /** Tells the customer the booking is confirmed and the staff member about the new booking. */
  public void bookingConfirmed(long bookingId) {
    send(
        bookingId,
        booking -> {
          User customer = booking.getCustomer();
          User staff = booking.getStaff().getUser();
          return List.of(
              message(
                  customer,
                  "Booking confirmed: " + headline(booking),
                  greeting(customer)
                      + "your booking is confirmed and paid.\n\n"
                      + details(booking)
                      + "Need to cancel? Cancel the booking before it starts and you will get a"
                      + " full refund.\n\nSee you soon!\n"),
              message(
                  staff,
                  "New booking: " + headline(booking),
                  greeting(staff)
                      + "a new booking was confirmed for you.\n\n"
                      + details(booking)
                      + "Customer: "
                      + customer.getFullName()
                      + "\n"));
        });
  }

  /**
   * Tells the customer why the booking was cancelled, and the staff member if the appointment had
   * been confirmed (an unpaid booking was never a firm appointment in their schedule).
   */
  public void bookingCancelled(BookingCancelledEvent event) {
    send(
        event.bookingId(),
        booking -> {
          User customer = booking.getCustomer();
          String refund =
              event.wasPaid()
                  ? "The payment of "
                      + amount(booking)
                      + " has been refunded. It can take a few days to appear on your"
                      + " statement.\n\n"
                  : "";
          List<SimpleMailMessage> messages = new ArrayList<>();
          messages.add(
              message(
                  customer,
                  "Booking cancelled: " + headline(booking),
                  greeting(customer)
                      + reasonText(event.reason())
                      + "\n\n"
                      + details(booking)
                      + refund
                      + "You are welcome to book another time.\n"));
          if (event.wasPaid()) {
            User staff = booking.getStaff().getUser();
            messages.add(
                message(
                    staff,
                    "Booking cancelled: " + headline(booking),
                    greeting(staff)
                        + "this booking was cancelled; the time is free again.\n\n"
                        + details(booking)
                        + "Customer: "
                        + customer.getFullName()
                        + "\n"));
          }
          return messages;
        });
  }

  /**
   * Tells the customer that a payment arrived for a booking that could no longer use it (the hold
   * had run out, or another checkout had already paid) and was refunded.
   */
  public void unusedPaymentRefunded(long bookingId) {
    send(
        bookingId,
        booking ->
            List.of(
                message(
                    booking.getCustomer(),
                    "Payment refunded: " + headline(booking),
                    greeting(booking.getCustomer())
                        + "we received a payment of "
                        + amount(booking)
                        + " for this booking after it had been released or already paid, so"
                        + " we have refunded it in full. It can take a few days to appear on your"
                        + " statement.\n\n"
                        + details(booking)
                        + "Booking status: "
                        + booking.getStatus()
                        + "\n")));
  }

  private void send(long bookingId, Function<Booking, List<SimpleMailMessage>> compose) {
    List<SimpleMailMessage> messages =
        readOnly.execute(
            status ->
                bookingRepository.findWithDetailsById(bookingId).map(compose).orElse(List.of()));
    for (SimpleMailMessage message : messages == null ? List.<SimpleMailMessage>of() : messages) {
      try {
        mailSender.send(message);
      } catch (MailException e) {
        // The exception text can contain email addresses, which are personal data.
        LOG.warn(
            "Could not send '{}' email for booking {}: {}",
            message.getSubject(),
            bookingId,
            e.getClass().getSimpleName());
        LOG.debug("Mail failure details", e);
      }
    }
  }

  private SimpleMailMessage message(User recipient, String subject, String text) {
    var message = new SimpleMailMessage();
    message.setFrom(from);
    message.setTo(recipient.getEmail());
    message.setSubject(singleLine(subject));
    message.setText(text);
    return message;
  }

  /** Names come from user input; a line break in a header would let them add headers. */
  private static String singleLine(String text) {
    return text.replaceAll("\\p{Cntrl}", " ");
  }

  private static String reasonText(BookingCancelledEvent.Reason reason) {
    return switch (reason) {
      case BY_CUSTOMER -> "your booking has been cancelled as you requested.";
      case BY_ADMIN -> "unfortunately we had to cancel your booking. We apologise.";
      case HOLD_EXPIRED ->
          "your booking was released because it was not paid in time. If a payment was still in"
              + " progress, it will be refunded automatically.";
    };
  }

  private static String greeting(User user) {
    return "Hello " + singleLine(user.getFullName()) + ",\n\n";
  }

  private String headline(Booking booking) {
    return booking.getService().getName() + " on " + SHORT.format(start(booking));
  }

  private String details(Booking booking) {
    ZonedDateTime start = start(booking);
    ZonedDateTime end = booking.getEndAt().atZone(zone);
    return "Service:  "
        + booking.getService().getName()
        + "\nWith:     "
        + booking.getStaff().getUser().getFullName()
        + "\nWhen:     "
        + DAY.format(start)
        + ", "
        + TIME.format(start)
        + "-"
        + TIME.format(end)
        + " ("
        + zone.getId()
        + ")\nPrice:    "
        + amount(booking)
        + "\nBooking:  #"
        + booking.getId()
        + "\n\n";
  }

  private ZonedDateTime start(Booking booking) {
    return booking.getStartAt().atZone(zone);
  }

  private static String amount(Booking booking) {
    return booking.getPrice().toPlainString()
        + " "
        + booking.getCurrency().toUpperCase(Locale.ROOT);
  }
}
