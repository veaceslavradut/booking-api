package dev.radut.booking.dto;

import dev.radut.booking.dto.validation.MaxUtf8Bytes;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.Set;

/** Creates a staff member together with their STAFF login account. */
public record CreateStaffRequest(
    @Schema(example = "lena@booking.local") @NotBlank @Email @Size(max = 254) String email,
    @Schema(description = "Initial password", example = "Staff123!")
        @NotBlank @Size(min = 8) @MaxUtf8Bytes(72)
        String password,
    @Schema(example = "Lena Park") @NotBlank @Size(max = 100) String fullName,
    @Schema(description = "Ids of the services this person provides", example = "[1, 2]") @NotNull Set<@NotNull Long> serviceIds) {}
