package dev.radut.booking.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.radut.booking.config.BusinessProperties;
import dev.radut.booking.config.NotificationProperties;
import dev.radut.booking.domain.Booking;
import dev.radut.booking.domain.Role;
import dev.radut.booking.domain.ServiceOffering;
import dev.radut.booking.domain.StaffMember;
import dev.radut.booking.domain.User;
import dev.radut.booking.repository.BookingRepository;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.Period;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;

@ExtendWith(MockitoExtension.class)
class NotificationServiceTest {

  private static final long BOOKING_ID = 42L;
  // 18:30 in Chisinau (UTC+2 in winter)
  private static final Instant START = Instant.parse("2026-12-11T16:30:00Z");

  @Mock private BookingRepository bookingRepository;
  @Mock private JavaMailSender mailSender;

  private NotificationService notificationService;

  @BeforeEach
  void setUp() {
    notificationService =
        new NotificationService(
            bookingRepository,
            mailSender,
            mock(PlatformTransactionManager.class),
            new NotificationProperties("Salon <no-reply@salon.test>"),
            new BusinessProperties(
                ZoneId.of("Europe/Chisinau"), Duration.ofMinutes(15), Period.ofDays(90)));

    var customer = new User("cora@example.com", "{bcrypt}hash", "Cora", Role.CUSTOMER);
    var anna = new StaffMember(new User("anna@example.com", "{bcrypt}hash", "Anna", Role.STAFF));
    var haircut = new ServiceOffering("Haircut", null, 45, new BigDecimal("30.00"));
    var booking =
        new Booking(
            customer,
            anna,
            haircut,
            START,
            START.plus(Duration.ofMinutes(45)),
            new BigDecimal("30.00"),
            "eur",
            START.minus(Duration.ofDays(1)));
    ReflectionTestUtils.setField(booking, "id", BOOKING_ID);
    lenient()
        .when(bookingRepository.findWithDetailsById(BOOKING_ID))
        .thenReturn(Optional.of(booking));
  }

  private List<SimpleMailMessage> sentMessages(int count) {
    var captor = ArgumentCaptor.forClass(SimpleMailMessage.class);
    verify(mailSender, times(count)).send(captor.capture());
    return captor.getAllValues();
  }

  @Test
  void shouldEmailCustomerAndStaff_whenBookingIsConfirmed() {
    // when
    notificationService.bookingConfirmed(BOOKING_ID);

    // then
    List<SimpleMailMessage> messages = sentMessages(2);
    SimpleMailMessage toCustomer = messages.get(0);
    assertThat(toCustomer.getFrom()).isEqualTo("Salon <no-reply@salon.test>");
    assertThat(toCustomer.getTo()).containsExactly("cora@example.com");
    assertThat(toCustomer.getSubject())
        .isEqualTo("Booking confirmed: Haircut on Fri 11 Dec at 18:30");
    assertThat(toCustomer.getText())
        .contains("Hello Cora")
        .contains("Friday, 11 December 2026, 18:30-19:15 (Europe/Chisinau)")
        .contains("With:     Anna")
        .contains("Price:    30.00 EUR")
        .contains("Booking:  #42");
    SimpleMailMessage toStaff = messages.get(1);
    assertThat(toStaff.getTo()).containsExactly("anna@example.com");
    assertThat(toStaff.getSubject()).startsWith("New booking: Haircut");
    assertThat(toStaff.getText()).contains("Customer: Cora");
  }

  @Test
  void shouldMentionRefund_andTellStaff_whenPaidBookingIsCancelled() {
    // when
    notificationService.bookingCancelled(
        new BookingCancelledEvent(BOOKING_ID, BookingCancelledEvent.Reason.BY_CUSTOMER, true));

    // then
    List<SimpleMailMessage> messages = sentMessages(2);
    assertThat(messages.get(0).getText())
        .contains("cancelled as you requested")
        .contains("The payment of 30.00 EUR has been refunded");
    assertThat(messages.get(1).getTo()).containsExactly("anna@example.com");
  }

  @Test
  void shouldOnlyEmailCustomer_whenUnpaidHoldExpires() {
    // when
    notificationService.bookingCancelled(
        new BookingCancelledEvent(BOOKING_ID, BookingCancelledEvent.Reason.HOLD_EXPIRED, false));

    // then
    SimpleMailMessage message = sentMessages(1).get(0);
    assertThat(message.getTo()).containsExactly("cora@example.com");
    assertThat(message.getText()).contains("not paid in time").contains("refunded automatically");
  }

  @Test
  void shouldApologise_whenAdminCancels() {
    // when
    notificationService.bookingCancelled(
        new BookingCancelledEvent(BOOKING_ID, BookingCancelledEvent.Reason.BY_ADMIN, false));

    // then
    assertThat(sentMessages(1).get(0).getText()).contains("we had to cancel your booking");
  }

  @Test
  void shouldKeepGoing_whenSmtpServerFails() {
    // given: the customer email fails
    doThrow(new MailSendException("SMTP down"))
        .doNothing()
        .when(mailSender)
        .send(any(SimpleMailMessage.class));

    // when
    notificationService.bookingConfirmed(BOOKING_ID);

    // then: no exception, and the staff member still gets theirs
    assertThat(sentMessages(2).get(1).getTo()).containsExactly("anna@example.com");
  }

  @Test
  void shouldSendNothing_whenBookingNoLongerExists() {
    // given
    when(bookingRepository.findWithDetailsById(7L)).thenReturn(Optional.empty());

    // when
    notificationService.bookingConfirmed(7L);

    // then
    verify(mailSender, never()).send(any(SimpleMailMessage.class));
  }

  @Test
  void shouldTellCustomer_whenUnusedPaymentWasRefunded() {
    // when
    notificationService.unusedPaymentRefunded(BOOKING_ID);

    // then
    SimpleMailMessage message = sentMessages(1).get(0);
    assertThat(message.getTo()).containsExactly("cora@example.com");
    assertThat(message.getSubject()).startsWith("Payment refunded: Haircut");
    assertThat(message.getText()).contains("we have refunded it in full");
  }

  @Test
  void shouldKeepSubjectOnOneLine_whenServiceNameContainsLineBreaks() {
    // given
    Booking booking = bookingRepository.findWithDetailsById(BOOKING_ID).orElseThrow();
    ReflectionTestUtils.setField(booking.getService(), "name", "Haircut\r\nBcc: evil@example.com");

    // when
    notificationService.bookingConfirmed(BOOKING_ID);

    // then
    assertThat(sentMessages(2).get(0).getSubject()).doesNotContain("\r", "\n");
  }
}
