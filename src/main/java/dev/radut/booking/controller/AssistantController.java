package dev.radut.booking.controller;

import dev.radut.booking.dto.AssistantRequest;
import dev.radut.booking.dto.AssistantResponse;
import dev.radut.booking.service.AssistantService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/assistant")
@Tag(name = "Assistant", description = "Find free slots from a plain-English request")
public class AssistantController {

  private final AssistantService assistantService;

  public AssistantController(AssistantService assistantService) {
    this.assistantService = assistantService;
  }

  @PostMapping("/book")
  @Operation(
      summary = "Suggest free slots for a free-text request (signed-in users)",
      description =
          "Understands requests such as \"Haircut on Friday after 6pm with Anna\". Uses Claude when"
              + " ANTHROPIC_API_KEY is set and a rule-based parser otherwise (or when the AI call"
              + " fails); interpretedBy says which one answered. Suggestions can be booked with"
              + " POST /api/bookings. Times in the request are read in the business time zone. At most"
              + " ASSISTANT_REQUESTS_PER_MINUTE requests per user per minute (429 otherwise).")
  public AssistantResponse book(
      @Valid @RequestBody AssistantRequest request, Authentication authentication) {
    return assistantService.suggest(
        Callers.userId(authentication), request.message(), request.timeZone());
  }
}
