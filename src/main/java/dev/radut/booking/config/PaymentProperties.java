package dev.radut.booking.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.time.Duration;
import org.hibernate.validator.constraints.time.DurationMax;
import org.hibernate.validator.constraints.time.DurationMin;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Payment settings, bound from {@code app.payments.*}.
 *
 * @param currency ISO 4217 code in lower case, e.g. {@code eur}. Prices are sent to Stripe in minor
 *     units (cents), so the currency must have two decimal places
 * @param holdTimeout how long a new, unpaid booking keeps its slot before it is cancelled. Opening
 *     the checkout extends the hold for as long as the checkout page is valid
 * @param holdCheckInterval how often expired holds are released
 * @param publicBaseUrl where clients reach this API; used to build the payment result pages and the
 *     fake checkout link
 * @param allowFakeProvider whether the fake provider may be used when no Stripe key is set. Only
 *     the demo profile turns it on: otherwise a forgotten key would let customers confirm bookings
 *     without paying
 * @param stripe Stripe test mode keys; when the secret key is empty, the fake provider is used
 */
@Validated
@ConfigurationProperties("app.payments")
public record PaymentProperties(
    @NotBlank @Pattern(regexp = "[a-z]{3}") @DefaultValue("eur") String currency,
    @NotNull @DurationMin(minutes = 5) @DurationMax(hours = 24) @DefaultValue("PT15M")
        Duration holdTimeout,
    @NotNull @DurationMin(seconds = 10) @DefaultValue("PT1M") Duration holdCheckInterval,
    @NotBlank @DefaultValue("http://localhost:8080") String publicBaseUrl,
    @DefaultValue("false") boolean allowFakeProvider,
    @Valid @DefaultValue Stripe stripe) {

  /**
   * @param secretKey a test mode secret key ({@code sk_test_...})
   * @param webhookSecret the signing secret of the webhook endpoint ({@code whsec_...})
   */
  public record Stripe(String secretKey, String webhookSecret) {

    public boolean enabled() {
      return secretKey != null && !secretKey.isBlank();
    }
  }
}
