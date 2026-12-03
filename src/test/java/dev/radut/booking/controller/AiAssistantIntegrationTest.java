package dev.radut.booking.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * With an API key configured the assistant asks Claude. The model is replaced by a mock, so the
 * tests need no key and spend nothing; the wiring, prompt options and fallback are real.
 */
@TestPropertySource(properties = "spring.ai.anthropic.api-key=sk-ant-test-not-used")
class AiAssistantIntegrationTest extends AbstractBookingIntegrationTest {

  @MockitoBean private ChatModel chatModel;

  private MvcTestResult ask(String message) {
    return mvc.post()
        .uri("/api/assistant/book")
        .header(HttpHeaders.AUTHORIZATION, bearer(customer))
        .contentType(MediaType.APPLICATION_JSON)
        .content("{\"message\":\"" + message + "\"}")
        .exchange();
  }

  @Test
  void shouldUseClaudesInterpretation_whenKeyIsConfigured() {
    // given: the model understood a request the rules cannot ("late afternoon", "Ann")
    when(chatModel.call(any(Prompt.class)))
        .thenReturn(
            new ChatResponse(
                List.of(
                    new Generation(
                        new AssistantMessage(
                            """
                            {"service":"Haircut","staff":"Anna","date":"%s",
                             "earliestTime":"16:00","latestTime":null}"""
                                .formatted(DAY))))));

    // when
    MvcTestResult response = ask("trim for me in the late afternoon a week from now, Ann pls");

    // then
    assertThat(response).hasStatusOk();
    assertThat(response).bodyJson().extractingPath("$.interpretedBy").isEqualTo("ai");
    assertThat(response)
        .bodyJson()
        .extractingPath("$.suggestions[*].start")
        .asArray()
        .containsExactly(at("16:00"), at("16:15"));
  }

  @Test
  void shouldFallBackToRules_whenClaudeIsUnavailable() {
    // given
    when(chatModel.call(any(Prompt.class))).thenThrow(new IllegalStateException("overloaded"));

    // when
    MvcTestResult response = ask("haircut on %s after 4pm".formatted(DAY));

    // then
    assertThat(response).hasStatusOk();
    assertThat(response).bodyJson().extractingPath("$.interpretedBy").isEqualTo("rules");
    assertThat(response).bodyJson().extractingPath("$.suggestions").asArray().hasSize(2);
  }
}
