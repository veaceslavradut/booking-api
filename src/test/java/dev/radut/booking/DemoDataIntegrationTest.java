package dev.radut.booking;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

/** The demo credentials published in the README must actually work. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("demo")
@Import(TestcontainersConfiguration.class)
class DemoDataIntegrationTest {

  @Autowired private MockMvcTester mvc;

  @ParameterizedTest
  @CsvSource({
    "admin@booking.local, Admin123!",
    "anna@booking.local, Staff123!",
    "mark@booking.local, Staff123!",
    "customer@booking.local, Customer123!"
  })
  void shouldLogInWithDemoCredentials(String email, String password) {
    // when
    var response =
        mvc.post()
            .uri("/api/auth/login")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}")
            .exchange();

    // then
    assertThat(response).hasStatusOk();
    assertThat(response).bodyJson().extractingPath("$.tokenType").isEqualTo("Bearer");
  }

  @Test
  void shouldSeedPublicCatalog() {
    // when
    var services = mvc.get().uri("/api/services").exchange();
    var staff = mvc.get().uri("/api/staff").exchange();

    // then
    assertThat(services).bodyJson().extractingPath("$.totalElements").isEqualTo(3);
    assertThat(staff).bodyJson().extractingPath("$.totalElements").isEqualTo(2);
    assertThat(staff).bodyJson().extractingPath("$.content[0].fullName").isEqualTo("Anna Novak");
    assertThat(staff).bodyJson().extractingPath("$.content[0].workingHours.length()").isEqualTo(5);
  }
}
