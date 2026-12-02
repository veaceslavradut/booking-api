package dev.radut.booking.dto;

import dev.radut.booking.dto.validation.MaxUtf8Bytes;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Self-registration of a new customer account. The role is always CUSTOMER. */
public record RegisterRequest(
    @Schema(example = "jane.doe@example.com") @NotBlank @Email @Size(max = 254) String email,
    // BCrypt cannot hash more than 72 bytes.
    @Schema(example = "S3cure-pass") @NotBlank @Size(min = 8) @MaxUtf8Bytes(72) String password,
    @Schema(example = "Jane Doe") @NotBlank @Size(max = 100) String fullName) {}
