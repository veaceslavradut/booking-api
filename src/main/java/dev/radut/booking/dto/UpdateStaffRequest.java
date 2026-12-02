package dev.radut.booking.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.Set;

/** Replaces the editable fields of a staff member. Email and password are managed separately. */
public record UpdateStaffRequest(
    @Schema(example = "Lena Park") @NotBlank @Size(max = 100) String fullName,
    @Schema(example = "true") @NotNull Boolean active,
    @Schema(example = "[1, 2]") @NotNull Set<@NotNull Long> serviceIds) {}
