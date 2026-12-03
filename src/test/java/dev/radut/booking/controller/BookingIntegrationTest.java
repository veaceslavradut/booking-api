package dev.radut.booking.controller;

import static dev.radut.booking.controller.ServiceOfferingIntegrationTest.idOf;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.radut.booking.AbstractIntegrationTest;
import dev.radut.booking.domain.Role;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

class BookingIntegrationTest extends AbstractIntegrationTest {

  private static final ZoneId BUSINESS_ZONE = ZoneId.of("Europe/Chisinau");
  private static final LocalDate DAY = LocalDate.now(BUSINESS_ZONE).plusDays(7);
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

  @Autowired private JdbcTemplate jdbcTemplate;

  private String admin;
  private String customer;
  private long haircutId;
  private long annaId;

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

  @Test
  void shouldCreatePendingBooking_andRemoveTheSlotFromAvailability() {
    // when
    MvcTestResult created = book(customer, at("09:00"));

    // then
    assertThat(created).hasStatus(HttpStatus.CREATED);
    assertThat(created).bodyJson().extractingPath("$.status").isEqualTo("PENDING_PAYMENT");
    assertThat(created).bodyJson().extractingPath("$.price").isEqualTo(30.0);
    assertThat(created).bodyJson().extractingPath("$.start").isEqualTo(at("09:00"));
    assertThat(created).bodyJson().extractingPath("$.end").isEqualTo(at("09:45"));
    assertThat(created).bodyJson().extractingPath("$.staffName").isEqualTo("Anna");

    MvcTestResult availability =
        mvc.get()
            .uri("/api/availability")
            .param("serviceId", String.valueOf(haircutId))
            .param("staffId", String.valueOf(annaId))
            .param("date", DAY.toString())
            .exchange();
    assertThat(availability).bodyJson().extractingPath("$.slots[0].start").isEqualTo(at("09:45"));
  }

  @Test
  void shouldAcceptStartInAnyOffset_whenItIsTheSameInstant() {
    // given: 09:00 in Chisinau written as UTC
    String utc =
        OffsetDateTime.parse(at("09:00"))
            .withOffsetSameInstant(java.time.ZoneOffset.UTC)
            .toString();

    // when
    MvcTestResult created = book(customer, utc);

    // then
    assertThat(created).hasStatus(HttpStatus.CREATED);
    assertThat(created).bodyJson().extractingPath("$.start").isEqualTo(at("09:00"));
  }

  @Test
  void shouldReturnConflict_whenSlotOverlapsAnExistingBooking() {
    // given
    book(customer, at("09:00"));
    String other = otherCustomer();

    // when
    MvcTestResult sameSlot = book(customer, at("09:00"));
    MvcTestResult overlapping = book(other, at("09:30"));
    MvcTestResult backToBack = book(other, at("09:45"));

    // then
    assertThat(sameSlot).hasStatus(HttpStatus.CONFLICT);
    assertThat(overlapping).hasStatus(HttpStatus.CONFLICT);
    assertThat(backToBack).hasStatus(HttpStatus.CREATED);
  }

  @Test
  void shouldReturnBadRequest_whenStartIsNotAnOfferedSlot() {
    // when
    MvcTestResult offGrid = book(customer, at("09:07"));
    MvcTestResult afterHours = book(customer, at("16:30"));

    // then
    assertThat(offGrid).hasStatus(HttpStatus.BAD_REQUEST);
    assertThat(afterHours).hasStatus(HttpStatus.BAD_REQUEST);
  }

  @Test
  void shouldLetOnlyCustomersBook() {
    // when
    MvcTestResult anonymous =
        mvc.post()
            .uri("/api/bookings")
            .contentType(MediaType.APPLICATION_JSON)
            .content(bookingJson(at("09:00")))
            .exchange();
    MvcTestResult asAdmin = book(admin, at("09:00"));

    // then
    assertThat(anonymous).hasStatus(HttpStatus.UNAUTHORIZED);
    assertThat(asAdmin).hasStatus(HttpStatus.FORBIDDEN);
  }

  @Test
  void shouldBookSlotOnlyOnce_whenManyCustomersTryAtTheSameTime() throws Exception {
    // given
    int attempts = 8;
    List<String> tokens = new ArrayList<>();
    for (int i = 0; i < attempts; i++) {
      tokens.add(tokenFor(saveUser("racer" + i + "@example.com", "Racer-pass", Role.CUSTOMER)));
    }
    var start = new CountDownLatch(1);
    List<Future<Integer>> results = new ArrayList<>();

    // when
    try (ExecutorService pool = Executors.newFixedThreadPool(attempts)) {
      for (String token : tokens) {
        Callable<Integer> attempt =
            () -> {
              start.await();
              return book(token, at("10:00")).getResponse().getStatus();
            };
        results.add(pool.submit(attempt));
      }
      start.countDown();
    }

    // then
    List<Integer> statuses = new ArrayList<>();
    for (Future<Integer> result : results) {
      statuses.add(result.get());
    }
    assertThat(statuses).filteredOn(status -> status == 201).hasSize(1);
    assertThat(statuses).filteredOn(status -> status == 409).hasSize(attempts - 1);
    assertThat(
            jdbcTemplate.queryForObject(
                "SELECT count(*) FROM bookings WHERE status <> 'CANCELLED'", Integer.class))
        .isEqualTo(1);
  }

  @Test
  void shouldRejectOverlappingRows_atDatabaseLevelEvenWithoutTheApplicationCheck() {
    // given
    long customerId = userRepository.findByEmail("customer@example.com").orElseThrow().getId();
    String insert =
        """
        INSERT INTO bookings (customer_id, staff_id, service_id, start_at, end_at, price, status)
        VALUES (?, ?, ?, ?::timestamptz, ?::timestamptz, 30.00, ?)""";
    jdbcTemplate.update(
        insert, customerId, annaId, haircutId, at("09:00"), at("09:45"), "CONFIRMED");

    // when / then
    assertThatThrownBy(
            () ->
                jdbcTemplate.update(
                    insert,
                    customerId,
                    annaId,
                    haircutId,
                    at("09:30"),
                    at("10:15"),
                    "PENDING_PAYMENT"))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining("ex_bookings_staff_overlap");
    // a cancelled booking does not hold the slot
    jdbcTemplate.update(
        insert, customerId, annaId, haircutId, at("09:30"), at("10:15"), "CANCELLED");
  }

  @Test
  void shouldCancelOwnBooking_andFreeTheSlot() {
    // given
    long bookingId = idOf(book(customer, at("09:00")));

    // when
    MvcTestResult cancelled = cancel(customer, bookingId);
    MvcTestResult again = cancel(customer, bookingId);

    // then
    assertThat(cancelled).hasStatusOk();
    assertThat(cancelled).bodyJson().extractingPath("$.status").isEqualTo("CANCELLED");
    assertThat(again).hasStatus(HttpStatus.CONFLICT);
    assertThat(book(otherCustomer(), at("09:00"))).hasStatus(HttpStatus.CREATED);
  }

  @Test
  void shouldHideBooking_fromOtherCustomers() {
    // given
    long bookingId = idOf(book(customer, at("09:00")));
    String stranger = otherCustomer();

    // when
    MvcTestResult view =
        mvc.get()
            .uri("/api/bookings/{id}", bookingId)
            .header(HttpHeaders.AUTHORIZATION, bearer(stranger))
            .exchange();
    MvcTestResult cancel = cancel(stranger, bookingId);

    // then
    assertThat(view).hasStatus(HttpStatus.NOT_FOUND);
    assertThat(cancel).hasStatus(HttpStatus.NOT_FOUND);
  }

  @Test
  void shouldListOnlyMyBookings() {
    // given
    book(customer, at("09:00"));
    book(customer, at("11:00"));
    book(otherCustomer(), at("13:00"));

    // when
    MvcTestResult mine =
        mvc.get()
            .uri("/api/bookings/me")
            .header(HttpHeaders.AUTHORIZATION, bearer(customer))
            .exchange();

    // then: newest appointment first
    assertThat(mine).hasStatusOk();
    assertThat(mine).bodyJson().extractingPath("$.totalElements").isEqualTo(2);
    assertThat(mine).bodyJson().extractingPath("$.content[0].start").isEqualTo(at("11:00"));
  }

  @Test
  void shouldShowStaffTheirSchedule_withoutCancelledBookings() {
    // given
    book(customer, at("09:00"));
    cancel(customer, idOf(book(customer, at("11:00"))));
    String anna = tokenFor(userRepository.findByEmail("anna@example.com").orElseThrow());

    // when
    MvcTestResult schedule =
        mvc.get()
            .uri("/api/staff/me/bookings?from={from}&to={to}", DAY, DAY)
            .header(HttpHeaders.AUTHORIZATION, bearer(anna))
            .exchange();
    MvcTestResult asCustomer =
        mvc.get()
            .uri("/api/staff/me/bookings?from={from}&to={to}", DAY, DAY)
            .header(HttpHeaders.AUTHORIZATION, bearer(customer))
            .exchange();

    // then
    assertThat(schedule).hasStatusOk();
    assertThat(schedule).bodyJson().extractingPath("$.length()").isEqualTo(1);
    assertThat(schedule).bodyJson().extractingPath("$[0].customerName").isEqualTo("Test User");
    assertThat(asCustomer).hasStatus(HttpStatus.FORBIDDEN);
  }

  private String otherCustomer() {
    return tokenFor(saveUser("other@example.com", "Other-pass", Role.CUSTOMER));
  }

  private static String at(String time) {
    return ZonedDateTime.of(DAY, LocalTime.parse(time), BUSINESS_ZONE)
        .format(DateTimeFormatter.ISO_OFFSET_DATE_TIME);
  }

  private String bookingJson(String startAt) {
    return """
        {"serviceId":%d,"staffId":%d,"startAt":"%s"}"""
        .formatted(haircutId, annaId, startAt);
  }

  private MvcTestResult book(String token, String startAt) {
    return mvc.post()
        .uri("/api/bookings")
        .header(HttpHeaders.AUTHORIZATION, bearer(token))
        .contentType(MediaType.APPLICATION_JSON)
        .content(bookingJson(startAt))
        .exchange();
  }

  private MvcTestResult cancel(String token, long bookingId) {
    return mvc.post()
        .uri("/api/bookings/{id}/cancel", bookingId)
        .header(HttpHeaders.AUTHORIZATION, bearer(token))
        .exchange();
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
