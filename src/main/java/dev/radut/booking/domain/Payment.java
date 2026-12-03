package dev.radut.booking.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.time.Instant;
import org.hibernate.annotations.CreationTimestamp;

/** One checkout attempt for a booking, at Stripe or at the fake provider. */
@Entity
@Table(name = "payments")
public class Payment {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "booking_id", nullable = false)
  private Booking booking;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 10)
  private PaymentProvider provider;

  @Column(name = "provider_session_id", nullable = false)
  private String providerSessionId;

  @Column(name = "provider_payment_id")
  private String providerPaymentId;

  @Column(name = "checkout_url", nullable = false)
  private String checkoutUrl;

  @Column(nullable = false, precision = 10, scale = 2)
  private BigDecimal amount;

  @Column(nullable = false, length = 3)
  private String currency;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 20)
  private PaymentStatus status;

  @Column(name = "expires_at", nullable = false)
  private Instant expiresAt;

  @CreationTimestamp
  @Column(name = "created_at", nullable = false, updatable = false)
  private Instant createdAt;

  @Column(name = "paid_at")
  private Instant paidAt;

  @Column(name = "refunded_at")
  private Instant refundedAt;

  @Version
  @Column(nullable = false)
  private long version;

  protected Payment() {
    // for JPA
  }

  public Payment(
      Booking booking,
      PaymentProvider provider,
      String providerSessionId,
      String checkoutUrl,
      BigDecimal amount,
      String currency,
      Instant expiresAt) {
    this.booking = booking;
    this.provider = provider;
    this.providerSessionId = providerSessionId;
    this.checkoutUrl = checkoutUrl;
    this.amount = amount;
    this.currency = currency;
    this.expiresAt = expiresAt;
    this.status = PaymentStatus.PENDING;
  }

  /** Whether the customer can still use the checkout page at {@code now}. */
  public boolean isOpen(Instant now) {
    return status == PaymentStatus.PENDING && expiresAt.isAfter(now);
  }

  public void succeed(String providerPaymentId, Instant now) {
    if (status == PaymentStatus.SUCCEEDED || status == PaymentStatus.REFUNDED) {
      throw new IllegalStateException("Payment " + id + " is already " + status);
    }
    this.status = PaymentStatus.SUCCEEDED;
    this.providerPaymentId = providerPaymentId;
    this.paidAt = now;
  }

  /** Marks a pending attempt as failed or expired; finished payments are left alone. */
  public void close(PaymentStatus outcome) {
    if (outcome != PaymentStatus.FAILED && outcome != PaymentStatus.EXPIRED) {
      throw new IllegalArgumentException("Not a closing status: " + outcome);
    }
    if (status == PaymentStatus.PENDING) {
      this.status = outcome;
    }
  }

  public void refund(Instant now) {
    if (status != PaymentStatus.SUCCEEDED) {
      throw new IllegalStateException("Only a successful payment can be refunded, not " + status);
    }
    this.status = PaymentStatus.REFUNDED;
    this.refundedAt = now;
  }

  public Long getId() {
    return id;
  }

  public Booking getBooking() {
    return booking;
  }

  public PaymentProvider getProvider() {
    return provider;
  }

  public String getProviderSessionId() {
    return providerSessionId;
  }

  public String getProviderPaymentId() {
    return providerPaymentId;
  }

  public String getCheckoutUrl() {
    return checkoutUrl;
  }

  public BigDecimal getAmount() {
    return amount;
  }

  public String getCurrency() {
    return currency;
  }

  public PaymentStatus getStatus() {
    return status;
  }

  public Instant getExpiresAt() {
    return expiresAt;
  }

  public Instant getPaidAt() {
    return paidAt;
  }

  public Instant getRefundedAt() {
    return refundedAt;
  }
}
