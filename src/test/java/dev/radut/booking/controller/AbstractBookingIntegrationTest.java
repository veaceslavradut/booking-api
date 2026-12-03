package dev.radut.booking.controller;

import static dev.radut.booking.controller.ServiceOfferingIntegrationTest.idOf;
import static org.assertj.core.api.Assertions.assertThat;

import dev.radut.booking.AbstractIntegrationTest;
import dev.radut.booking.domain.Role;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * Shared data for booking and payment tests: a 45-minute haircut for 30.00 and Anna, who works
 * 09:00-17:00 every day. Bookings go to {@link #DAY}, a week from today.
 */
abstract class AbstractBookingIntegrationTest extends AbstractIntegrationTest {

  protected static final ZoneId BUSINESS_ZONE = ZoneId.of("Europe/Chisinau");
  protected static final LocalDate DAY = LocalDate.now(BUSINESS_ZONE).plusDays(7);

  private static final String ALL_WEEK =
      """
      {"days":[
        {"dayOfWeek":"MONDAY","startTime":"09:00","endTime":"17:00"},
        {"dayOfWeek":"TUESDAY","startTime":"09:00","endTime":"17:00"},
        {"dayOfWeek":"WEDNESDAY","startTime":"09:00","endTime":"17:00"},
        {"dayOfWeek":"THURSDAY","startTime":"09:00","endTime":"17:00"},
        {"dayOfWeek":"FRIDAY","startTime":"09:00","endTime":"17:00"},
        {"dayOfWeek":"SATURDAY","startTime":"09:00","endTime":"17:00"},
        {"dayOfWeek":"SUNDAY","startTime":"09:00","endTime":"17:00"}]}""";

  protected String admin;
  protected String customer;
  protected long haircutId;
  protected long annaId;

  @BeforeEach
  void createStaffWithSchedule() {
    admin = adminToken();
    customer = customerToken();
    haircutId =
        idOf(
            adminSend(
                "POST",
                "/api/services",
                """
                {"name":"Haircut","durationMinutes":45,"price":30.00}"""));
    annaId =
        idOf(
            adminSend(
                "POST",
                "/api/staff",
                """
                {"email":"anna@example.com","password":"Staff-pass","fullName":"Anna",\
                "serviceIds":[%d]}"""
                    .formatted(haircutId)));
    assertThat(adminSend("PUT", "/api/staff/" + annaId + "/working-hours", ALL_WEEK)).hasStatusOk();
  }

  protected String otherCustomer() {
    return tokenFor(saveUser("other@example.com", "Other-pass", Role.CUSTOMER));
  }

  /** A local time on {@link #DAY} in the business zone, as the API writes it. */
  protected static String at(String time) {
    return ZonedDateTime.of(DAY, LocalTime.parse(time), BUSINESS_ZONE)
        .format(DateTimeFormatter.ISO_OFFSET_DATE_TIME);
  }

  protected String bookingJson(String startAt) {
    return """
        {"serviceId":%d,"staffId":%d,"startAt":"%s"}"""
        .formatted(haircutId, annaId, startAt);
  }

  protected MvcTestResult book(String token, String startAt) {
    return mvc.post()
        .uri("/api/bookings")
        .header(HttpHeaders.AUTHORIZATION, bearer(token))
        .contentType(MediaType.APPLICATION_JSON)
        .content(bookingJson(startAt))
        .exchange();
  }

  protected MvcTestResult cancel(String token, long bookingId) {
    return post(token, "/api/bookings/" + bookingId + "/cancel");
  }

  protected MvcTestResult getBooking(String token, long bookingId) {
    return mvc.get()
        .uri("/api/bookings/{id}", bookingId)
        .header(HttpHeaders.AUTHORIZATION, bearer(token))
        .exchange();
  }

  protected MvcTestResult post(String token, String uri) {
    return mvc.post().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(token)).exchange();
  }

  private MvcTestResult adminSend(String method, String uri, String json) {
    var request = "PUT".equals(method) ? mvc.put().uri(uri) : mvc.post().uri(uri);
    return request
        .header(HttpHeaders.AUTHORIZATION, bearer(admin))
        .contentType(MediaType.APPLICATION_JSON)
        .content(json)
        .exchange();
  }
}
