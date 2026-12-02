package dev.radut.booking;

import static org.assertj.core.api.Assertions.assertThat;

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
  @CsvSource({"admin@booking.local, Admin123!", "customer@booking.local, Customer123!"})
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
}
