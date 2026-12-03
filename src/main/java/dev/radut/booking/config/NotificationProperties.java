package dev.radut.booking.config;

import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Email notification settings, bound from {@code app.notifications.*}.
 *
 * @param from the sender, optionally with a display name: {@code Salon <no-reply@salon.com>}
 */
@Validated
@ConfigurationProperties("app.notifications")
public record NotificationProperties(
    @NotBlank @DefaultValue("Booking Demo <no-reply@booking.local>") String from) {}
