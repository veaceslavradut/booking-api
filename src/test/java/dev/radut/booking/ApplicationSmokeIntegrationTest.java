package dev.radut.booking;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class ApplicationSmokeIntegrationTest {

  @Autowired private MockMvcTester mvc;

  @Test
  void shouldReportHealthUp_whenDatabaseIsReachable() {
    // when
    var response = mvc.get().uri("/actuator/health").exchange();

    // then
    assertThat(response).hasStatusOk();
    assertThat(response).bodyJson().extractingPath("$.status").isEqualTo("UP");
  }

  @Test
  void shouldExposeOpenApiDocument() {
    // when
    var response = mvc.get().uri("/v3/api-docs").exchange();

    // then
    assertThat(response).hasStatusOk();
    assertThat(response).bodyJson().extractingPath("$.info.title").isEqualTo("Booking API");
  }

  @Test
  void shouldReturnProblemDetail_whenEndpointDoesNotExist() {
    // when
    var response = mvc.get().uri("/api/does-not-exist").with(jwt()).exchange();

    // then
    assertThat(response).hasStatus(HttpStatus.NOT_FOUND);
    assertThat(response).bodyJson().extractingPath("$.status").isEqualTo(404);
  }
}
