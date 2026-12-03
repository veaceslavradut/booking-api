package dev.radut.booking.config;

import jakarta.validation.constraints.Positive;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Booking assistant limits, bound from {@code app.assistant.*}.
 *
 * @param requestsPerMinute assistant requests per user and minute
 * @param aiRequestsPerMinute calls to the paid AI API per minute for all users together; requests
 *     above it are answered by the rule-based parser
 */
@Validated
@ConfigurationProperties("app.assistant")
public record AssistantProperties(
    @Positive @DefaultValue("10") int requestsPerMinute,
    @Positive @DefaultValue("60") int aiRequestsPerMinute) {}
