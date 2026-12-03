package dev.radut.booking.controller;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** Without ANTHROPIC_API_KEY (as in CI) the assistant answers with the rule-based parser. */
class AssistantIntegrationTest extends AbstractBookingIntegrationTest {

  private MvcTestResult ask(String token, String body) {
    var request =
        mvc.post().uri("/api/assistant/book").contentType(MediaType.APPLICATION_JSON).content(body);
    return token == null
        ? request.exchange()
        : request.header(HttpHeaders.AUTHORIZATION, bearer(token)).exchange();
  }

  @Test
  void shouldSuggestBookableSlots_withRuleBasedParser() {
    // given: Anna works until 17:00 and one of the afternoon slots is already booked
    assertThat(book(customer, at("15:30"))).hasStatus(HttpStatus.CREATED);

    // when
    MvcTestResult response =
        ask(
            customer,
            """
            {"message":"Haircut on %s after 3pm with Anna"}"""
                .formatted(DAY));

    // then: 15:00 overlaps the 15:30 booking, 15:15-16:00 too, so 16:15 is the only one left
    assertThat(response).hasStatusOk();
    assertThat(response).bodyJson().extractingPath("$.interpretedBy").isEqualTo("rules");
    assertThat(response)
        .bodyJson()
        .extractingPath("$.interpretation.serviceId")
        .isEqualTo((int) haircutId);
    assertThat(response).bodyJson().extractingPath("$.interpretation.staffName").isEqualTo("Anna");
    assertThat(response)
        .bodyJson()
        .extractingPath("$.interpretation.earliest")
        .asString()
        .startsWith("15:00");
    assertThat(response)
        .bodyJson()
        .extractingPath("$.suggestions[*].start")
        .asArray()
        .containsExactly(at("16:15"));
  }

  @Test
  void shouldReturnBookableSuggestion_thatTheBookingEndpointAccepts() {
    // given
    MvcTestResult suggestion =
        ask(
            customer,
            """
            {"message":"haircut on %s at 10am"}"""
                .formatted(DAY));
    assertThat(suggestion).hasStatusOk();

    // when: book the first suggestion as is
    MvcTestResult booking = book(customer, at("10:00"));

    // then
    assertThat(suggestion)
        .bodyJson()
        .extractingPath("$.suggestions[0].start")
        .isEqualTo(at("10:00"));
    assertThat(booking).hasStatus(HttpStatus.CREATED);
  }

  @Test
  void shouldAskWhichService_whenRequestNamesNone() {
    // when
    MvcTestResult response =
        ask(
            customer,
            """
        {"message":"something relaxing tomorrow"}""");

    // then
    assertThat(response).hasStatusOk();
    assertThat(response)
        .bodyJson()
        .extractingPath("$.message")
        .isEqualTo("Which service would you like? We offer: Haircut");
  }

  @Test
  void shouldRequireSignIn_whenNoTokenIsSent() {
    assertThat(
            ask(
                null,
                """
        {"message":"haircut"}"""))
        .hasStatus(HttpStatus.UNAUTHORIZED);
  }

  @Test
  void shouldRejectRequest_whenMessageIsBlank() {
    // when
    MvcTestResult response = ask(customer, "{\"message\":\"  \"}");

    // then
    assertThat(response).hasStatus(HttpStatus.BAD_REQUEST);
  }

  @Test
  void shouldRejectRequest_whenMessageIsTooLong() {
    // when
    MvcTestResult response = ask(customer, "{\"message\":\"" + "a".repeat(501) + "\"}");

    // then
    assertThat(response).hasStatus(HttpStatus.BAD_REQUEST);
  }
}
