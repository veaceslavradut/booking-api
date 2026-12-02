package dev.radut.booking.config;

import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import java.time.Period;
import java.time.ZoneId;
import org.hibernate.validator.constraints.time.DurationMax;
import org.hibernate.validator.constraints.time.DurationMin;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Business settings, bound from {@code app.business.*}.
 *
 * @param timeZone the zone the business operates in. Working hours are local times in this zone,
 *     and the {@code date} of an availability query is a day of this zone's calendar
 * @param slotStep the distance between possible start times, e.g. 15 minutes gives 09:00, 09:15,
 *     09:30 and so on
 * @param bookingHorizon how far ahead customers can look and book, counted from today
 */
@Validated
@ConfigurationProperties("app.business")
public record BusinessProperties(
    @NotNull @DefaultValue("Europe/Chisinau") ZoneId timeZone,
    @NotNull @DurationMin(minutes = 5) @DurationMax(hours = 4) @DefaultValue("PT15M")
        Duration slotStep,
    @NotNull @DefaultValue("P90D") Period bookingHorizon) {}
