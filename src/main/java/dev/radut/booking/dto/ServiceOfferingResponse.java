package dev.radut.booking.dto;

import java.math.BigDecimal;

public record ServiceOfferingResponse(
    Long id,
    String name,
    String description,
    int durationMinutes,
    BigDecimal price,
    boolean active) {}
