package dev.radut.booking.controller;

import static dev.radut.booking.controller.ServiceOfferingIntegrationTest.idOf;
import static org.assertj.core.api.Assertions.assertThat;

import dev.radut.booking.AbstractIntegrationTest;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.TemporalAdjusters;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

class AvailabilityIntegrationTest extends AbstractIntegrationTest {

  private static final ZoneId BUSINESS_ZONE = ZoneId.of("Europe/Chisinau");

  /** A Monday safely in the future, so no slot is dropped for having started already. */
  private static final LocalDate NEXT_MONDAY =
      LocalDate.now(BUSINESS_ZONE).plusDays(1).with(TemporalAdjusters.next(DayOfWeek.MONDAY));

  private String admin;
  private long haircutId;
  private long beardTrimId;
  private long annaId;

  @BeforeEach
  void createStaffWithSchedule() {
    admin = adminToken();
    haircutId = idOf(post("/api/services", serviceJson("Haircut", 45)));
    beardTrimId = idOf(post("/api/services", serviceJson("Beard trim", 20)));
    annaId =
        idOf(
            post(
                "/api/staff",
                """
                {"email":"anna@example.com","password":"Staff-pass","fullName":"Anna",\
                "serviceIds":[%d]}"""
                    .formatted(haircutId)));
    MvcTestResult schedule =
        mvc.put()
            .uri("/api/staff/{id}/working-hours", annaId)
            .header(HttpHeaders.AUTHORIZATION, bearer(admin))
            .contentType(MediaType.APPLICATION_JSON)
            .content(
                """
                {"days":[{"dayOfWeek":"MONDAY","startTime":"09:00","endTime":"17:00"}]}""")
            .exchange();
    assertThat(schedule).hasStatusOk();
  }

  @Test
  void shouldListFreeSlotsPublicly_withUtcOffsetInEveryTime() {
    // when
    MvcTestResult response = availability(haircutId, annaId, NEXT_MONDAY.toString(), null);

    // then: 45-minute slots every 15 minutes from 09:00, the last one ends at 17:00
    assertThat(response).hasStatusOk();
    assertThat(response).bodyJson().extractingPath("$.slots.length()").isEqualTo(30);
    assertThat(response)
        .bodyJson()
        .extractingPath("$.slots[0].start")
        .isEqualTo(businessTime("09:00"));
    assertThat(response)
        .bodyJson()
        .extractingPath("$.slots[29].end")
        .isEqualTo(businessTime("17:00"));
    assertThat(response).bodyJson().extractingPath("$.timeZone").isEqualTo("Europe/Chisinau");
    assertThat(response).bodyJson().extractingPath("$.durationMinutes").isEqualTo(45);
  }

  @Test
  void shouldConvertSlotsToCallersTimeZone() {
    // when
    MvcTestResult response =
        availability(haircutId, annaId, NEXT_MONDAY.toString(), "America/New_York");

    // then
    String expected =
        ZonedDateTime.of(NEXT_MONDAY, LocalTime.of(9, 0), BUSINESS_ZONE)
            .withZoneSameInstant(ZoneId.of("America/New_York"))
            .format(DateTimeFormatter.ISO_OFFSET_DATE_TIME);
    assertThat(response).hasStatusOk();
    assertThat(response).bodyJson().extractingPath("$.slots[0].start").isEqualTo(expected);
    assertThat(response).bodyJson().extractingPath("$.timeZone").isEqualTo("America/New_York");
    assertThat(response)
        .bodyJson()
        .extractingPath("$.businessTimeZone")
        .isEqualTo("Europe/Chisinau");
  }

  @Test
  void shouldReturnEmptyList_onDayOff() {
    // when
    MvcTestResult response =
        availability(haircutId, annaId, NEXT_MONDAY.plusDays(1).toString(), null);

    // then
    assertThat(response).hasStatusOk();
    assertThat(response).bodyJson().extractingPath("$.slots").asArray().isEmpty();
  }

  @Test
  void shouldReturnBadRequest_whenStaffDoesNotProvideService() {
    // when
    MvcTestResult response = availability(beardTrimId, annaId, NEXT_MONDAY.toString(), null);

    // then
    assertThat(response).hasStatus(HttpStatus.BAD_REQUEST);
    assertThat(response)
        .bodyJson()
        .extractingPath("$.detail")
        .isEqualTo("Staff member %d does not provide service %d".formatted(annaId, beardTrimId));
  }

  @Test
  void shouldReturnBadRequest_whenTimeZoneIsUnknown() {
    // when
    MvcTestResult response =
        availability(haircutId, annaId, NEXT_MONDAY.toString(), "Mars/Olympus");

    // then
    assertThat(response).hasStatus(HttpStatus.BAD_REQUEST);
  }

  @Test
  void shouldReturnBadRequest_whenDateIsNotIsoOrOutsideHorizon() {
    // when
    MvcTestResult notIso = availability(haircutId, annaId, "07.12.2026", null);
    MvcTestResult tooFar =
        availability(haircutId, annaId, NEXT_MONDAY.plusYears(1).toString(), null);

    // then
    assertThat(notIso).hasStatus(HttpStatus.BAD_REQUEST);
    assertThat(tooFar).hasStatus(HttpStatus.BAD_REQUEST);
  }

  @Test
  void shouldReturnBadRequest_whenParameterIsMissing() {
    // when
    MvcTestResult response =
        mvc.get().uri("/api/availability?serviceId={id}", haircutId).exchange();

    // then
    assertThat(response).hasStatus(HttpStatus.BAD_REQUEST);
  }

  @Test
  void shouldReturnNotFound_whenStaffIsUnknown() {
    // when
    MvcTestResult response = availability(haircutId, 999, NEXT_MONDAY.toString(), null);

    // then
    assertThat(response).hasStatus(HttpStatus.NOT_FOUND);
  }

  @Test
  void shouldReturnNotFound_whenServiceIsUnknown() {
    // when
    MvcTestResult response = availability(999, annaId, NEXT_MONDAY.toString(), null);

    // then
    assertThat(response).hasStatus(HttpStatus.NOT_FOUND);
  }

  private MvcTestResult availability(long serviceId, long staffId, String date, String zone) {
    var request =
        mvc.get()
            .uri("/api/availability")
            .param("serviceId", String.valueOf(serviceId))
            .param("staffId", String.valueOf(staffId))
            .param("date", date);
    if (zone != null) {
      request.param("timeZone", zone);
    }
    return request.exchange();
  }

  private static String businessTime(String time) {
    return ZonedDateTime.of(NEXT_MONDAY, LocalTime.parse(time), BUSINESS_ZONE)
        .format(DateTimeFormatter.ISO_OFFSET_DATE_TIME);
  }

  private MvcTestResult post(String uri, String json) {
    return mvc.post()
        .uri(uri)
        .header(HttpHeaders.AUTHORIZATION, bearer(admin))
        .contentType(MediaType.APPLICATION_JSON)
        .content(json)
        .exchange();
  }

  private static String serviceJson(String name, int minutes) {
    return """
        {"name":"%s","durationMinutes":%d,"price":20.00}"""
        .formatted(name, minutes);
  }
}
