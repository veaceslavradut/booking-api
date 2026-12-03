package dev.radut.booking.payment;

import com.google.gson.JsonParseException;
import com.stripe.StripeClient;
import com.stripe.exception.EventDataObjectDeserializationException;
import com.stripe.exception.SignatureVerificationException;
import com.stripe.exception.StripeException;
import com.stripe.model.Event;
import com.stripe.model.StripeObject;
import com.stripe.model.checkout.Session;
import com.stripe.net.RequestOptions;
import com.stripe.net.Webhook;
import com.stripe.param.RefundCreateParams;
import com.stripe.param.checkout.SessionCreateParams;
import com.stripe.param.checkout.SessionCreateParams.LineItem;
import com.stripe.param.checkout.SessionCreateParams.LineItem.PriceData;
import com.stripe.param.checkout.SessionCreateParams.LineItem.PriceData.ProductData;
import dev.radut.booking.domain.PaymentProvider;
import java.math.BigDecimal;
import java.math.RoundingMode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Stripe Checkout in test mode. The customer pays on a page hosted by Stripe; Stripe then calls the
 * webhook, which is the only source of truth for "paid" (the redirect to the success page is not).
 */
public class StripePaymentGateway implements PaymentGateway {

  private static final String PAID = "paid";
  private static final String ALREADY_REFUNDED = "charge_already_refunded";

  private static final Logger LOG = LoggerFactory.getLogger(StripePaymentGateway.class);

  private final StripeClient client;
  private final String webhookSecret;
  private final String publicBaseUrl;

  public StripePaymentGateway(StripeClient client, String webhookSecret, String publicBaseUrl) {
    this.client = client;
    this.webhookSecret = webhookSecret;
    this.publicBaseUrl = publicBaseUrl;
  }

  @Override
  public PaymentProvider provider() {
    return PaymentProvider.STRIPE;
  }

  @Override
  public CheckoutSession createCheckout(CheckoutRequest request) {
    String bookingId = String.valueOf(request.bookingId());
    SessionCreateParams params =
        SessionCreateParams.builder()
            .setMode(SessionCreateParams.Mode.PAYMENT)
            // Cards settle immediately. Delayed methods (bank debits) could succeed after the
            // hold has ended, and the customer would get a refund instead of the appointment.
            .addAllowedPaymentMethodType(SessionCreateParams.AllowedPaymentMethodType.CARD)
            .setClientReferenceId(bookingId)
            .putMetadata("bookingId", bookingId)
            .setCustomerEmail(request.customerEmail())
            .setExpiresAt(request.expiresAt().getEpochSecond())
            .setSuccessUrl(publicBaseUrl + "/payment/success.html?booking=" + bookingId)
            .setCancelUrl(publicBaseUrl + "/payment/cancelled.html?booking=" + bookingId)
            .addLineItem(
                LineItem.builder()
                    .setQuantity(1L)
                    .setPriceData(
                        PriceData.builder()
                            .setCurrency(request.currency())
                            .setUnitAmount(minorUnits(request.amount()))
                            .setProductData(
                                ProductData.builder().setName(request.description()).build())
                            .build())
                    .build())
            .build();
    try {
      Session session =
          client.v1().checkout().sessions().create(params, idempotent(request.idempotencyKey()));
      return new CheckoutSession(session.getId(), session.getUrl());
    } catch (StripeException e) {
      throw new PaymentProviderException("Stripe could not create a checkout session", e);
    }
  }

  @Override
  public void expireCheckout(String sessionId) {
    try {
      client.v1().checkout().sessions().expire(sessionId);
    } catch (com.stripe.exception.InvalidRequestException e) {
      // Already completed or expired: nothing left to close.
      LOG.info("Checkout session {} was already closed: {}", sessionId, e.getCode());
    } catch (StripeException e) {
      throw new PaymentProviderException("Stripe could not close the checkout session", e);
    }
  }

  @Override
  public PaymentEvent parseWebhook(String payload, String signatureHeader) {
    Event event;
    try {
      event = Webhook.constructEvent(payload, signatureHeader, webhookSecret);
    } catch (SignatureVerificationException e) {
      throw new InvalidWebhookException("Invalid Stripe signature", e);
    } catch (JsonParseException e) {
      // The SDK parses the JSON before it checks the signature.
      throw new InvalidWebhookException("Unreadable webhook payload", e);
    }
    if (Boolean.TRUE.equals(event.getLivemode())) {
      LOG.warn("Ignoring live mode event {}: only test mode is supported", event.getId());
      return PaymentEvent.ignored();
    }
    return switch (event.getType()) {
      // Card payments are paid at completion; delayed methods report later with async events.
      case "checkout.session.completed" -> {
        Session session = session(event);
        yield PAID.equals(session.getPaymentStatus()) ? completed(session) : PaymentEvent.ignored();
      }
      case "checkout.session.async_payment_succeeded" -> completed(session(event));
      case "checkout.session.async_payment_failed" ->
          new PaymentEvent(PaymentEvent.Type.FAILED, session(event).getId(), null);
      case "checkout.session.expired" ->
          new PaymentEvent(PaymentEvent.Type.EXPIRED, session(event).getId(), null);
      default -> PaymentEvent.ignored();
    };
  }

  @Override
  public void refund(String providerPaymentId, String idempotencyKey) {
    try {
      client
          .v1()
          .refunds()
          .create(
              RefundCreateParams.builder().setPaymentIntent(providerPaymentId).build(),
              idempotent(idempotencyKey));
    } catch (com.stripe.exception.InvalidRequestException e) {
      if (!ALREADY_REFUNDED.equals(e.getCode())) {
        throw new PaymentProviderException("Stripe could not refund the payment", e);
      }
      LOG.info("Payment {} was already refunded", providerPaymentId);
    } catch (StripeException e) {
      throw new PaymentProviderException("Stripe could not refund the payment", e);
    }
  }

  private static PaymentEvent completed(Session session) {
    return new PaymentEvent(
        PaymentEvent.Type.COMPLETED, session.getId(), session.getPaymentIntent());
  }

  /**
   * The SDK only deserializes events whose API version matches its own; the unsafe fallback still
   * reads the few session fields used here when the webhook endpoint is pinned to another version.
   */
  private static Session session(Event event) {
    try {
      StripeObject object =
          event.getDataObjectDeserializer().getObject().isPresent()
              ? event.getDataObjectDeserializer().getObject().get()
              : event.getDataObjectDeserializer().deserializeUnsafe();
      if (object instanceof Session session) {
        return session;
      }
      throw new InvalidWebhookException("Expected a checkout session in " + event.getType(), null);
    } catch (EventDataObjectDeserializationException e) {
      throw new InvalidWebhookException("Unreadable Stripe event " + event.getId(), e);
    }
  }

  /** Stripe expects amounts in the smallest currency unit, e.g. 30.00 EUR as 3000 cents. */
  static long minorUnits(BigDecimal amount) {
    return amount.setScale(2, RoundingMode.UNNECESSARY).movePointRight(2).longValueExact();
  }

  private static RequestOptions idempotent(String key) {
    return RequestOptions.builder().setIdempotencyKey(key).build();
  }
}
