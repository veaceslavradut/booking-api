package dev.radut.booking.controller;

import static dev.radut.booking.controller.ServiceOfferingIntegrationTest.idOf;
import static org.assertj.core.api.Assertions.assertThat;

import dev.radut.booking.AbstractIntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

class StaffIntegrationTest extends AbstractIntegrationTest {

  private String admin;
  private long haircutId;
  private long beardTrimId;

  @BeforeEach
  void createServices() {
    admin = adminToken();
    haircutId = idOf(send("POST", "/api/services", serviceJson("Haircut", 45)));
    beardTrimId = idOf(send("POST", "/api/services", serviceJson("Beard trim", 20)));
  }

  @Test
  void shouldCreateStaffMember_whoCanThenLogInAsStaff() {
    // when
    MvcTestResult created = createAnna();

    // then
    assertThat(created).hasStatus(HttpStatus.CREATED);
    assertThat(created).bodyJson().extractingPath("$.fullName").isEqualTo("Anna Novak");
    assertThat(created).bodyJson().extractingPath("$.services[0].name").isEqualTo("Beard trim");
    assertThat(created).bodyJson().extractingPath("$.services[1].name").isEqualTo("Haircut");
    assertThat(created).bodyJson().doesNotHavePath("$.email");

    MvcTestResult login =
        mvc.post()
            .uri("/api/auth/login")
            .contentType(MediaType.APPLICATION_JSON)
            .content(
                """
                {"email":"anna@example.com","password":"Staff-pass"}""")
            .exchange();
    assertThat(login).hasStatusOk();
    assertThat(userRepository.findByEmail("anna@example.com"))
        .hasValueSatisfying(user -> assertThat(user.getRole()).hasToString("STAFF"));
  }

  @Test
  void shouldRejectUnknownServiceIds_withoutCreatingTheAccount() {
    // when
    MvcTestResult response =
        send(
            "POST",
            "/api/staff",
            """
            {"email":"anna@example.com","password":"Staff-pass","fullName":"Anna",\
            "serviceIds":[%d, 999]}"""
                .formatted(haircutId));

    // then
    assertThat(response).hasStatus(HttpStatus.BAD_REQUEST);
    assertThat(response)
        .bodyJson()
        .extractingPath("$.detail")
        .isEqualTo("Unknown service ids: [999]");
    assertThat(userRepository.findByEmail("anna@example.com")).isEmpty();
  }

  @Test
  void shouldReplaceWeeklySchedule_includingRemovingAndReAddingDays() {
    // given
    long staffId = idOf(createAnna());
    putSchedule(
        staffId,
        """
        {"days":[{"dayOfWeek":"MONDAY","startTime":"09:00","endTime":"17:00"},
                 {"dayOfWeek":"TUESDAY","startTime":"09:00","endTime":"17:00"}]}""");

    // when: Monday changes, Tuesday is dropped, Friday is added
    MvcTestResult response =
        putSchedule(
            staffId,
            """
            {"days":[{"dayOfWeek":"FRIDAY","startTime":"12:00","endTime":"20:00"},
                     {"dayOfWeek":"MONDAY","startTime":"10:00","endTime":"14:00"}]}""");

    // then
    assertThat(response).hasStatusOk();
    assertThat(response).bodyJson().extractingPath("$.workingHours.length()").isEqualTo(2);
    assertThat(response)
        .bodyJson()
        .extractingPath("$.workingHours[0].dayOfWeek")
        .isEqualTo("MONDAY");
    assertThat(response)
        .bodyJson()
        .extractingPath("$.workingHours[0].startTime")
        .isEqualTo("10:00:00");
    assertThat(response)
        .bodyJson()
        .extractingPath("$.workingHours[1].dayOfWeek")
        .isEqualTo("FRIDAY");

    MvcTestResult publicView = mvc.get().uri("/api/staff/{id}", staffId).exchange();
    assertThat(publicView).bodyJson().extractingPath("$.workingHours.length()").isEqualTo(2);
  }

  @Test
  void shouldRejectSchedule_whenEndIsNotAfterStart() {
    // given
    long staffId = idOf(createAnna());

    // when
    MvcTestResult response =
        putSchedule(
            staffId,
            """
            {"days":[{"dayOfWeek":"MONDAY","startTime":"17:00","endTime":"09:00"}]}""");

    // then
    assertThat(response).hasStatus(HttpStatus.BAD_REQUEST);
    assertThat(response).bodyJson().hasPath("$.errors['days[0].startBeforeEnd']");
  }

  @Test
  void shouldRejectSchedule_whenDayIsRepeated() {
    // given
    long staffId = idOf(createAnna());

    // when
    MvcTestResult response =
        putSchedule(
            staffId,
            """
            {"days":[{"dayOfWeek":"MONDAY","startTime":"09:00","endTime":"12:00"},
                     {"dayOfWeek":"MONDAY","startTime":"13:00","endTime":"17:00"}]}""");

    // then
    assertThat(response).hasStatus(HttpStatus.BAD_REQUEST);
    assertThat(response)
        .bodyJson()
        .extractingPath("$.detail")
        .isEqualTo("MONDAY appears more than once; send one interval per day");
  }

  @Test
  void shouldHideDeactivatedStaff_fromPublicList() {
    // given
    long staffId = idOf(createAnna());

    // when
    MvcTestResult deleted = send("DELETE", "/api/staff/" + staffId, null);

    // then
    assertThat(deleted).hasStatus(HttpStatus.NO_CONTENT);
    MvcTestResult publicList = mvc.get().uri("/api/staff").exchange();
    assertThat(publicList).bodyJson().extractingPath("$.totalElements").isEqualTo(0);
  }

  @Test
  void shouldUpdateNameServicesAndActiveFlag() {
    // given
    long staffId = idOf(createAnna());

    // when
    MvcTestResult updated =
        send(
            "PUT",
            "/api/staff/" + staffId,
            """
            {"fullName":"Anna N.","active":false,"serviceIds":[%d]}"""
                .formatted(haircutId));

    // then
    assertThat(updated).hasStatusOk();
    assertThat(updated).bodyJson().extractingPath("$.fullName").isEqualTo("Anna N.");
    assertThat(updated).bodyJson().extractingPath("$.active").isEqualTo(false);
    assertThat(updated).bodyJson().extractingPath("$.services.length()").isEqualTo(1);
  }

  @Test
  void shouldForbidCustomerFromChangingWorkingHours() {
    // given
    long staffId = idOf(createAnna());

    // when
    MvcTestResult response =
        mvc.put()
            .uri("/api/staff/{id}/working-hours", staffId)
            .header(HttpHeaders.AUTHORIZATION, bearer(customerToken()))
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"days\":[]}")
            .exchange();

    // then
    assertThat(response).hasStatus(HttpStatus.FORBIDDEN);
  }

  private MvcTestResult createAnna() {
    return send(
        "POST",
        "/api/staff",
        """
        {"email":"anna@example.com","password":"Staff-pass","fullName":"Anna Novak",\
        "serviceIds":[%d, %d]}"""
            .formatted(haircutId, beardTrimId));
  }

  private MvcTestResult putSchedule(long staffId, String json) {
    return send("PUT", "/api/staff/" + staffId + "/working-hours", json);
  }

  private MvcTestResult send(String method, String uri, String json) {
    var request =
        switch (method) {
          case "POST" -> mvc.post().uri(uri);
          case "PUT" -> mvc.put().uri(uri);
          case "DELETE" -> mvc.delete().uri(uri);
          default -> throw new IllegalArgumentException(method);
        };
    request.header(HttpHeaders.AUTHORIZATION, bearer(admin));
    if (json != null) {
      request.contentType(MediaType.APPLICATION_JSON).content(json);
    }
    return request.exchange();
  }

  private static String serviceJson(String name, int minutes) {
    return """
        {"name":"%s","durationMinutes":%d,"price":20.00}"""
        .formatted(name, minutes);
  }

  @Test
  void shouldReturnConflict_whenStaffEmailIsTaken_andLeaveNoStaffRowBehind() {
    // given
    createAnna();

    // when
    MvcTestResult duplicate = createAnna();

    // then
    assertThat(duplicate).hasStatus(HttpStatus.CONFLICT);
    MvcTestResult adminList =
        mvc.get()
            .uri("/api/staff?includeInactive=true")
            .header(HttpHeaders.AUTHORIZATION, bearer(admin))
            .exchange();
    assertThat(adminList).bodyJson().extractingPath("$.totalElements").isEqualTo(1);
  }

  @Test
  void shouldNotLetNonAdminsListInactiveStaff() {
    // when
    MvcTestResult anonymous = mvc.get().uri("/api/staff?includeInactive=true").exchange();
    MvcTestResult customer =
        mvc.get()
            .uri("/api/staff?includeInactive=true")
            .header(HttpHeaders.AUTHORIZATION, bearer(customerToken()))
            .exchange();

    // then
    assertThat(anonymous).hasStatus(HttpStatus.UNAUTHORIZED);
    assertThat(customer).hasStatus(HttpStatus.FORBIDDEN);
  }

  @Test
  void shouldReturnNotFound_forDeactivatedStaffUnlessCallerIsAdmin() {
    // given
    long staffId = idOf(createAnna());
    send("DELETE", "/api/staff/" + staffId, null);

    // when
    MvcTestResult anonymous = mvc.get().uri("/api/staff/{id}", staffId).exchange();
    MvcTestResult asAdmin =
        mvc.get()
            .uri("/api/staff/{id}", staffId)
            .header(HttpHeaders.AUTHORIZATION, bearer(admin))
            .exchange();

    // then
    assertThat(anonymous).hasStatus(HttpStatus.NOT_FOUND);
    assertThat(asAdmin).hasStatusOk();
  }

  @Test
  void shouldHideRetiredServices_fromPublicStaffView() {
    // given
    long staffId = idOf(createAnna());
    send("DELETE", "/api/services/" + beardTrimId, null);

    // when
    MvcTestResult response = mvc.get().uri("/api/staff/{id}", staffId).exchange();

    // then
    assertThat(response).bodyJson().extractingPath("$.services.length()").isEqualTo(1);
    assertThat(response).bodyJson().extractingPath("$.services[0].name").isEqualTo("Haircut");
    assertThat(response).bodyJson().doesNotHavePath("$.userId");
  }
}
