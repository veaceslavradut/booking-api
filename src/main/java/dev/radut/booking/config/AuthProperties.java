package dev.radut.booking.config;

import jakarta.validation.constraints.Positive;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Login and registration settings, bound from {@code app.auth.*}.
 *
 * @param requestsPerMinute login and registration attempts per client address and minute
 */
@Validated
@ConfigurationProperties("app.auth")
public record AuthProperties(@Positive @DefaultValue("20") int requestsPerMinute) {}
