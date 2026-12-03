package dev.radut.booking.controller;

import static dev.radut.booking.controller.ServiceOfferingIntegrationTest.idOf;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.jayway.jsonpath.JsonPath;
import dev.radut.booking.TestcontainersConfiguration;
import dev.radut.booking.service.BookingService;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.client.RestClient;
import org.testcontainers.containers.GenericContainer;

/** Booking emails end to end: the app sends real SMTP to Mailpit and the test reads its inbox. */
class NotificationIntegrationTest extends AbstractBookingIntegrationTest {

  @Autowired private GenericContainer<?> mailpitContainer;
  @Autowired private BookingService bookingService;
  @Autowired private JdbcTemplate jdbcTemplate;

  private RestClient mailpit;

  @BeforeEach
  void emptyInbox() {
    mailpit =
        RestClient.create(
            "http://"
                + mailpitContainer.getHost()
                + ":"
                + mailpitContainer.getMappedPort(TestcontainersConfiguration.MAILPIT_API_PORT));
    mailpit.delete().uri("/api/v1/messages").retrieve().toBodilessEntity();
  }

  /**
   * Subjects of the messages to this address once there are exactly {@code expected} of them and no
   * more arrive for a moment; emails are sent asynchronously.
   */
  private List<String> subjectsTo(String address, int expected) {
    return await()
        .atMost(Duration.ofSeconds(10))
        .during(Duration.ofMillis(500))
        .until(
            () -> {
              String json =
                  mailpit
                      .get()
                      .uri("/api/v1/search?query={query}", "to:" + address)
                      .retrieve()
                      .body(String.class);
              List<String> subjects = JsonPath.read(json, "$.messages[*].Subject");
              return subjects;
            },
            subjects -> subjects.size() == expected);
  }

  private long payWithFakeProvider(long bookingId) throws Exception {
    String checkoutUrl =
        JsonPath.read(
            post(customer, "/api/bookings/" + bookingId + "/payment")
                .getResponse()
                .getContentAsString(),
            "$.checkoutUrl");
    assertThat(post(customer, checkoutUrl.substring(checkoutUrl.indexOf("/api/")))).hasStatusOk();
    return bookingId;
  }

  @Test
  void shouldEmailCustomerAndStaff_whenBookingIsPaid() throws Exception {
    // given
    long bookingId = idOf(book(customer, at("10:00")));

    // when
    payWithFakeProvider(bookingId);

    // then
    assertThat(subjectsTo("customer@example.com", 1))
        .singleElement()
        .asString()
        .startsWith("Booking confirmed: Haircut on");
    assertThat(subjectsTo("anna@example.com", 1))
        .singleElement()
        .asString()
        .startsWith("New booking: Haircut on");
  }

  @Test
  void shouldEmailRefundNotice_whenPaidBookingIsCancelled() throws Exception {
    // given
    long bookingId = payWithFakeProvider(idOf(book(customer, at("11:00"))));
    subjectsTo("customer@example.com", 1);

    // when
    assertThat(cancel(customer, bookingId)).hasStatusOk();

    // then
    assertThat(subjectsTo("customer@example.com", 2))
        .anySatisfy(subject -> assertThat(subject).startsWith("Booking cancelled: Haircut"));
    assertThat(subjectsTo("anna@example.com", 2))
        .anySatisfy(subject -> assertThat(subject).startsWith("Booking cancelled: Haircut"));
  }

  @Test
  void shouldTellCustomer_whenUnpaidHoldExpires() throws Exception {
    // given
    long bookingId = idOf(book(customer, at("12:00")));
    jdbcTemplate.update(
        "UPDATE bookings SET hold_expires_at = now() - INTERVAL '1 minute' WHERE id = ?",
        bookingId);

    // when
    bookingService.releaseExpiredHolds();

    // then
    assertThat(subjectsTo("customer@example.com", 1))
        .singleElement()
        .asString()
        .startsWith("Booking cancelled: Haircut");
  }
}
