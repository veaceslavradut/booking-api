package dev.radut.booking.controller;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import dev.radut.booking.AbstractIntegrationTest;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

class ServiceOfferingIntegrationTest extends AbstractIntegrationTest {

  private static final String HAIRCUT =
      """
      {"name":"Haircut","description":"Wash and cut","durationMinutes":45,"price":30.00}""";

  @Test
  void shouldLetAdminCreateService_andAnyoneReadIt() {
    // given
    String admin = adminToken();

    // when
    MvcTestResult created = create(admin, HAIRCUT);

    // then
    assertThat(created).hasStatus(HttpStatus.CREATED);
    assertThat(created).bodyJson().extractingPath("$.active").isEqualTo(true);
    long id = idOf(created);

    MvcTestResult anonymousGet = mvc.get().uri("/api/services/{id}", id).exchange();
    assertThat(anonymousGet).hasStatusOk();
    assertThat(anonymousGet).bodyJson().extractingPath("$.name").isEqualTo("Haircut");
    assertThat(anonymousGet).bodyJson().extractingPath("$.price").isEqualTo(30.0);
  }

  @Test
  void shouldForbidCustomer_andRequireTokenFromAnonymous_whenCreatingService() {
    // when
    MvcTestResult asCustomer = create(customerToken(), HAIRCUT);
    MvcTestResult anonymous =
        mvc.post()
            .uri("/api/services")
            .contentType(MediaType.APPLICATION_JSON)
            .content(HAIRCUT)
            .exchange();

    // then
    assertThat(asCustomer).hasStatus(HttpStatus.FORBIDDEN);
    assertThat(anonymous).hasStatus(HttpStatus.UNAUTHORIZED);
  }

  @Test
  void shouldReturnConflict_whenNameDiffersOnlyByCase() {
    // given
    String admin = adminToken();
    create(admin, HAIRCUT);

    // when
    MvcTestResult duplicate = create(admin, HAIRCUT.replace("Haircut", "HAIRCUT"));

    // then
    assertThat(duplicate).hasStatus(HttpStatus.CONFLICT);
    assertThat(duplicate).hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
  }

  @Test
  void shouldValidateDurationAndPrice() {
    // when
    MvcTestResult response =
        create(
            adminToken(),
            """
            {"name":"Bad","durationMinutes":2,"price":-1}""");

    // then
    assertThat(response).hasStatus(HttpStatus.BAD_REQUEST);
    assertThat(response).bodyJson().hasPath("$.errors.durationMinutes");
    assertThat(response).bodyJson().hasPath("$.errors.price");
  }

  @Test
  void shouldHideDeactivatedService_fromPublicListButNotFromAdmin() {
    // given
    String admin = adminToken();
    long id = idOf(create(admin, HAIRCUT));
    create(admin, HAIRCUT.replace("Haircut", "Beard trim"));

    // when
    MvcTestResult deleted =
        mvc.delete()
            .uri("/api/services/{id}", id)
            .header(HttpHeaders.AUTHORIZATION, bearer(admin))
            .exchange();

    // then
    assertThat(deleted).hasStatus(HttpStatus.NO_CONTENT);

    MvcTestResult publicList = mvc.get().uri("/api/services").exchange();
    assertThat(publicList).bodyJson().extractingPath("$.totalElements").isEqualTo(1);
    assertThat(publicList).bodyJson().extractingPath("$.content[0].name").isEqualTo("Beard trim");

    MvcTestResult adminList =
        mvc.get()
            .uri("/api/services?includeInactive=true")
            .header(HttpHeaders.AUTHORIZATION, bearer(admin))
            .exchange();
    assertThat(adminList).bodyJson().extractingPath("$.totalElements").isEqualTo(2);
  }

  @Test
  void shouldNotLetNonAdminsSeeInactiveServices() {
    // when
    MvcTestResult anonymous = mvc.get().uri("/api/services?includeInactive=true").exchange();
    MvcTestResult customer =
        mvc.get()
            .uri("/api/services?includeInactive=true")
            .header(HttpHeaders.AUTHORIZATION, bearer(customerToken()))
            .exchange();

    // then
    assertThat(anonymous).hasStatus(HttpStatus.UNAUTHORIZED);
    assertThat(anonymous).hasHeader(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
    assertThat(customer).hasStatus(HttpStatus.FORBIDDEN);
  }

  @Test
  void shouldReturnNotFound_forInactiveServiceUnlessCallerIsAdmin() {
    // given
    String admin = adminToken();
    long id = idOf(create(admin, HAIRCUT.replace("}", ",\"active\":false}")));

    // when
    MvcTestResult anonymous = mvc.get().uri("/api/services/{id}", id).exchange();
    MvcTestResult asAdmin =
        mvc.get()
            .uri("/api/services/{id}", id)
            .header(HttpHeaders.AUTHORIZATION, bearer(admin))
            .exchange();

    // then
    assertThat(anonymous).hasStatus(HttpStatus.NOT_FOUND);
    assertThat(asAdmin).hasStatusOk();
    assertThat(asAdmin).bodyJson().extractingPath("$.active").isEqualTo(false);
  }

  @Test
  void shouldReplaceService_whenAdminUpdatesIt() {
    // given
    String admin = adminToken();
    long id = idOf(create(admin, HAIRCUT));

    // when
    MvcTestResult updated =
        mvc.put()
            .uri("/api/services/{id}", id)
            .header(HttpHeaders.AUTHORIZATION, bearer(admin))
            .contentType(MediaType.APPLICATION_JSON)
            .content(
                """
                {"name":"Long haircut","durationMinutes":60,"price":40.00,"active":true}""")
            .exchange();

    // then
    assertThat(updated).hasStatusOk();
    assertThat(updated).bodyJson().extractingPath("$.name").isEqualTo("Long haircut");
    assertThat(updated).bodyJson().extractingPath("$.durationMinutes").isEqualTo(60);
    assertThat(updated).bodyJson().extractingPath("$.description").isNull();
  }

  @Test
  void shouldReturnNotFound_forUnknownService() {
    // when
    MvcTestResult response = mvc.get().uri("/api/services/999").exchange();

    // then
    assertThat(response).hasStatus(HttpStatus.NOT_FOUND);
    assertThat(response).bodyJson().extractingPath("$.detail").isEqualTo("Service 999 not found");
  }

  private MvcTestResult create(String token, String json) {
    return mvc.post()
        .uri("/api/services")
        .header(HttpHeaders.AUTHORIZATION, bearer(token))
        .contentType(MediaType.APPLICATION_JSON)
        .content(json)
        .exchange();
  }

  static long idOf(MvcTestResult result) {
    Number id =
        JsonPath.read(
            new String(result.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8),
            "$.id");
    return id.longValue();
  }
}
