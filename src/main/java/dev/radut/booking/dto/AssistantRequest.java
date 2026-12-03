package dev.radut.booking.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * @param message what the customer wants, in plain English
 * @param timeZone optional IANA zone to express the suggested times in; the request itself is
 *     always read in the business time zone ("after 6pm" means 6pm at the salon)
 */
public record AssistantRequest(
    @Schema(example = "Haircut on Friday after 6pm with Anna") @NotBlank @Size(max = 500) String message,
    @Schema(example = "Europe/Chisinau") @Size(max = 64) String timeZone) {}
