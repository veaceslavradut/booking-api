package dev.radut.booking.config;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import org.hibernate.validator.constraints.time.DurationMin;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * JWT settings, bound from {@code app.security.jwt.*}.
 *
 * @param secret HMAC signing secret, at least 32 bytes
 * @param allowRandomSecret when {@code true} and no secret is set, a random key is generated on
 *     startup; meant for the demo profile only, because tokens stop working after a restart
 * @param ttl lifetime of issued access tokens. Roles are read from the token, so a role change
 *     takes effect when the current token expires; keep this short
 * @param issuer value of the {@code iss} claim, checked when tokens are validated
 */
@Validated
@ConfigurationProperties("app.security.jwt")
public record JwtProperties(
    String secret,
    @DefaultValue("false") boolean allowRandomSecret,
    @NotNull @DurationMin(minutes = 1) @DefaultValue("PT1H") Duration ttl,
    @NotBlank @DefaultValue("booking-api") String issuer) {}
