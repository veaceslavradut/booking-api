package dev.radut.booking.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

/** Creates or fully replaces a service. */
public record ServiceOfferingRequest(
    @Schema(example = "Haircut") @NotBlank @Size(max = 100) String name,
    @Schema(example = "Wash, cut and style.") @Size(max = 1000) String description,
    @Schema(example = "45") @NotNull @Min(5) @Max(480) Integer durationMinutes,
    @Schema(example = "30.00") @NotNull @DecimalMin("0.00") @Digits(integer = 8, fraction = 2) BigDecimal price,
    @Schema(
            description = "Omit to keep the current state on update; new services default to true",
            example = "true")
        Boolean active) {}
