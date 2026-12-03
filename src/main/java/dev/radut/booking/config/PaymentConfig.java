package dev.radut.booking.config;

import com.stripe.StripeClient;
import dev.radut.booking.payment.FakePaymentGateway;
import dev.radut.booking.payment.PaymentGateway;
import dev.radut.booking.payment.StripePaymentGateway;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Picks the payment provider: Stripe when a secret key is configured, otherwise the fake provider.
 * Scheduling is enabled here for the job that releases unpaid holds.
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(PaymentProperties.class)
@EnableScheduling
public class PaymentConfig {

  private static final Logger LOG = LoggerFactory.getLogger(PaymentConfig.class);

  @Bean
  PaymentGateway paymentGateway(PaymentProperties properties) {
    PaymentProperties.Stripe stripe = properties.stripe();
    if (!stripe.enabled()) {
      if (!properties.allowFakeProvider()) {
        throw new IllegalStateException(
            "Set STRIPE_SECRET_KEY and STRIPE_WEBHOOK_SECRET, or run with the demo profile to use"
                + " the fake payment provider");
      }
      LOG.warn("No STRIPE_SECRET_KEY set: using the FAKE payment provider (demo only)");
      return new FakePaymentGateway(properties.publicBaseUrl());
    }
    if (!stripe.secretKey().startsWith("sk_test_") && !stripe.secretKey().startsWith("rk_test_")) {
      throw new IllegalStateException(
          "Only Stripe test mode keys (sk_test_... or rk_test_...) are supported");
    }
    if (stripe.webhookSecret() == null || !stripe.webhookSecret().startsWith("whsec_")) {
      throw new IllegalStateException(
          "STRIPE_WEBHOOK_SECRET (whsec_...) is required when STRIPE_SECRET_KEY is set");
    }
    LOG.info("Using Stripe test mode for payments");
    // Short timeouts: Stripe is called while a database connection is held.
    StripeClient client =
        StripeClient.builder()
            .setApiKey(stripe.secretKey())
            .setConnectTimeout(5_000)
            .setReadTimeout(15_000)
            .setMaxNetworkRetries(2)
            .build();
    return new StripePaymentGateway(client, stripe.webhookSecret(), properties.publicBaseUrl());
  }
}
