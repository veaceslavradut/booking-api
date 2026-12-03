package dev.radut.booking.controller;

import static org.assertj.core.api.Assertions.assertThat;

import dev.radut.booking.AbstractIntegrationTest;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** Its own context with a low limit; the other tests run with a limit high enough to never hit. */
@TestPropertySource(properties = "app.auth.requests-per-minute=2")
class AuthRateLimitIntegrationTest extends AbstractIntegrationTest {

  /** Each test uses its own client address, because the limiter lives as long as the context. */
  private MvcTestResult send(String uri, String clientAddress) {
    return mvc.post()
        .uri(uri)
        .with(
            request -> {
              request.setRemoteAddr(clientAddress);
              return request;
            })
        .contentType(MediaType.APPLICATION_JSON)
        .content(
            "{\"email\":\"nobody@example.com\",\"password\":\"wrong-password\","
                + "\"fullName\":\"Nobody\"}")
        .exchange();
  }

  @ParameterizedTest
  @CsvSource({"/api/auth/login, 203.0.113.1", "/api/auth/register, 203.0.113.2"})
  void shouldReturn429_whenTooManyAttemptsComeFromOneAddress(String uri, String clientAddress) {
    // given: two attempts are allowed, whatever their outcome
    assertThat(send(uri, clientAddress).getResponse().getStatus()).isNotEqualTo(429);
    assertThat(send(uri, clientAddress).getResponse().getStatus()).isNotEqualTo(429);

    // when
    MvcTestResult third = send(uri, clientAddress);

    // then
    assertThat(third).hasStatus(HttpStatus.TOO_MANY_REQUESTS);
    assertThat(third).bodyJson().extractingPath("$.title").isEqualTo("Too Many Requests");
    assertThat(third)
        .bodyJson()
        .extractingPath("$.detail")
        .isEqualTo("Too many login or registration attempts; try again in a minute");
  }
}
