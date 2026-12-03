package dev.radut.booking.controller;

import static dev.radut.booking.controller.ServiceOfferingIntegrationTest.idOf;
import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import dev.radut.booking.service.BookingService;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** The payment flow without a Stripe account: the default when no Stripe keys are set. */
class FakePaymentIntegrationTest extends AbstractBookingIntegrationTest {

  @Autowired private JdbcTemplate jdbcTemplate;
  @Autowired private BookingService bookingService;

  private static String checkoutPath(MvcTestResult checkout) {
    String url =
        JsonPath.read(
            new String(checkout.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8),
            "$.checkoutUrl");
    return URI.create(url).getPath();
  }

  private MvcTestResult startCheckout(String token, long bookingId) {
    return post(token, "/api/bookings/" + bookingId + "/payment");
  }

  @Test
  void shouldConfirmBooking_afterFakePayment() {
    // given
    long bookingId = idOf(book(customer, at("09:00")));

    // when
    MvcTestResult checkout = startCheckout(customer, bookingId);
    MvcTestResult paid = post(customer, checkoutPath(checkout));

    // then
    assertThat(checkout).hasStatusOk();
    assertThat(checkout).bodyJson().extractingPath("$.provider").isEqualTo("FAKE");
    assertThat(checkout).bodyJson().extractingPath("$.amount").isEqualTo(30.0);
    assertThat(checkout).bodyJson().extractingPath("$.currency").isEqualTo("eur");
    assertThat(paid).hasStatusOk();
    assertThat(paid).bodyJson().extractingPath("$.status").isEqualTo("SUCCEEDED");

    MvcTestResult booking = getBooking(customer, bookingId);
    assertThat(booking).bodyJson().extractingPath("$.status").isEqualTo("CONFIRMED");
    assertThat(booking).bodyJson().extractingPath("$.paymentDeadline").isNull();
  }

  @Test
  void shouldReturnSameCheckout_whenStartedTwice() {
    // given
    long bookingId = idOf(book(customer, at("09:00")));

    // when
    MvcTestResult first = startCheckout(customer, bookingId);
    MvcTestResult second = startCheckout(customer, bookingId);

    // then
    assertThat(checkoutPath(second)).isEqualTo(checkoutPath(first));
  }

  @Test
  void shouldBeIdempotent_whenFakePaymentIsRepeated() {
    // given
    long bookingId = idOf(book(customer, at("09:00")));
    String path = checkoutPath(startCheckout(customer, bookingId));
    post(customer, path);

    // when
    MvcTestResult again = post(customer, path);

    // then
    assertThat(again).hasStatusOk();
    assertThat(
            jdbcTemplate.queryForObject(
                "SELECT count(*) FROM payments WHERE status = 'SUCCEEDED'", Integer.class))
        .isEqualTo(1);
  }

  @Test
  void shouldRefusePayment_forPaidOrForeignBookings() {
    // given
    long bookingId = idOf(book(customer, at("09:00")));
    String path = checkoutPath(startCheckout(customer, bookingId));
    String stranger = otherCustomer();

    // when
    MvcTestResult strangerPays = post(stranger, path);
    MvcTestResult strangerStarts = startCheckout(stranger, bookingId);
    post(customer, path);
    MvcTestResult payAgain = startCheckout(customer, bookingId);

    // then
    assertThat(strangerPays).hasStatus(HttpStatus.NOT_FOUND);
    assertThat(strangerStarts).hasStatus(HttpStatus.NOT_FOUND);
    assertThat(payAgain).hasStatus(HttpStatus.CONFLICT);
  }

  @Test
  void shouldRefundPayment_whenPaidBookingIsCancelled() {
    // given
    long bookingId = idOf(book(customer, at("09:00")));
    post(customer, checkoutPath(startCheckout(customer, bookingId)));

    // when
    MvcTestResult cancelled = cancel(customer, bookingId);

    // then
    assertThat(cancelled).hasStatusOk();
    assertThat(cancelled).bodyJson().extractingPath("$.status").isEqualTo("CANCELLED");
    assertThat(
            jdbcTemplate.queryForObject(
                "SELECT status FROM payments WHERE booking_id = ?", String.class, bookingId))
        .isEqualTo("REFUNDED");
  }

  @Test
  void shouldReleaseSlot_whenUnpaidHoldExpires() {
    // given: a booking whose hold ran out a minute ago
    long bookingId = idOf(book(customer, at("09:00")));
    jdbcTemplate.update(
        "UPDATE bookings SET hold_expires_at = now() - INTERVAL '1 minute' WHERE id = ?",
        bookingId);

    // when
    int released = bookingService.releaseExpiredHolds();

    // then
    assertThat(released).isEqualTo(1);
    assertThat(getBooking(customer, bookingId))
        .bodyJson()
        .extractingPath("$.status")
        .isEqualTo("CANCELLED");
    assertThat(startCheckout(customer, bookingId)).hasStatus(HttpStatus.CONFLICT);
    assertThat(book(otherCustomer(), at("09:00"))).hasStatus(HttpStatus.CREATED);
  }

  @Test
  void shouldDisableWebhook_withoutStripe() {
    // when
    MvcTestResult response =
        mvc.post()
            .uri("/api/payments/webhook")
            .header("Stripe-Signature", "t=1,v1=00")
            .content("{}")
            .exchange();

    // then
    assertThat(response).hasStatus(HttpStatus.NOT_FOUND);
  }

  @Test
  void shouldClosePaymentPage_whenUnpaidBookingIsCancelled() {
    // given
    long bookingId = idOf(book(customer, at("09:00")));
    String path = checkoutPath(startCheckout(customer, bookingId));

    // when
    cancel(customer, bookingId);
    MvcTestResult lateAttempt = post(customer, path);

    // then
    assertThat(lateAttempt).hasStatus(HttpStatus.CONFLICT);
    assertThat(
            jdbcTemplate.queryForObject(
                "SELECT status FROM payments WHERE booking_id = ?", String.class, bookingId))
        .isEqualTo("EXPIRED");
  }

  @Test
  void shouldCompleteBooking_whenPaidAppointmentHasEnded() {
    // given: a paid booking moved to yesterday
    long bookingId = idOf(book(customer, at("09:00")));
    post(customer, checkoutPath(startCheckout(customer, bookingId)));
    long daysBack = ChronoUnit.DAYS.between(LocalDate.now(BUSINESS_ZONE), DAY) + 1;
    jdbcTemplate.update(
        "UPDATE bookings SET start_at = start_at - ? * INTERVAL '1 day',"
            + " end_at = end_at - ? * INTERVAL '1 day' WHERE id = ?",
        daysBack,
        daysBack,
        bookingId);

    // when
    bookingService.completeFinishedBookings();

    // then
    assertThat(getBooking(customer, bookingId))
        .bodyJson()
        .extractingPath("$.status")
        .isEqualTo("COMPLETED");
    assertThat(cancel(customer, bookingId)).hasStatus(HttpStatus.CONFLICT);
  }
}
