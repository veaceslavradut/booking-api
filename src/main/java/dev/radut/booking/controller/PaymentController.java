package dev.radut.booking.controller;

import dev.radut.booking.dto.CheckoutResponse;
import dev.radut.booking.service.PaymentService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
@Tag(name = "Payments", description = "Stripe Checkout, its webhook and the fake demo provider")
public class PaymentController {

  private final PaymentService paymentService;

  public PaymentController(PaymentService paymentService) {
    this.paymentService = paymentService;
  }

  @PostMapping("/bookings/{id}/payment")
  @PreAuthorize("hasRole('CUSTOMER')")
  @Operation(
      summary = "Start paying for my booking (customer)",
      description =
          "Returns a checkout URL. With Stripe, send the customer there; with the fake provider,"
              + " POST to it as the customer. Calling again returns the checkout that is still"
              + " open. The booking becomes CONFIRMED once the payment is reported.")
  public CheckoutResponse startCheckout(@PathVariable long id, Authentication authentication) {
    return paymentService.startCheckout(id, Callers.userId(authentication));
  }

  @PostMapping("/payments/webhook")
  @Operation(
      summary = "Stripe webhook (called by Stripe)",
      description =
          "Verifies the Stripe-Signature header and applies checkout.session.* events. Returns"
              + " 404 when Stripe is not configured.")
  public void webhook(
      @RequestBody String payload, @RequestHeader("Stripe-Signature") String signature) {
    paymentService.handleWebhook(payload, signature);
  }

  @PostMapping("/payments/fake/{sessionId}/complete")
  @PreAuthorize("hasRole('CUSTOMER')")
  @Operation(
      summary = "Pay with the fake provider (customer, demo only)",
      description = "Simulates a successful payment. 404 when Stripe is configured.")
  public CheckoutResponse completeFakeCheckout(
      @PathVariable String sessionId, Authentication authentication) {
    return paymentService.completeFakeCheckout(sessionId, Callers.userId(authentication));
  }
}
