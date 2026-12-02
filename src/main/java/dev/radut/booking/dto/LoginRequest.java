package dev.radut.booking.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Email and password exchanged for an access token. */
public record LoginRequest(
    @Schema(example = "customer@booking.local") @NotBlank @Size(max = 254) String email,
    @Schema(example = "Customer123!") @NotBlank @Size(max = 72) String password) {}
