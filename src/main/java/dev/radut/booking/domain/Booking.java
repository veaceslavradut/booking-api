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

/**
 * A customer's appointment with a staff member for one service. Overlapping live bookings of the
 * same staff member are rejected by the {@code ex_bookings_staff_overlap} database constraint.
 */
@Entity
@Table(name = "bookings")
public class Booking {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "customer_id", nullable = false)
  private User customer;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "staff_id", nullable = false)
  private StaffMember staff;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "service_id", nullable = false)
  private ServiceOffering service;

  @Column(name = "start_at", nullable = false)
  private Instant startAt;

  @Column(name = "end_at", nullable = false)
  private Instant endAt;

  /** The price at booking time; the service price may change later. */
  @Column(nullable = false, precision = 10, scale = 2)
  private BigDecimal price;

  @Column(nullable = false, length = 3)
  private String currency;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 20)
  private BookingStatus status;

  @Column(name = "payment_id")
  private String paymentId;

  @CreationTimestamp
  @Column(name = "created_at", nullable = false, updatable = false)
  private Instant createdAt;

  @Column(name = "cancelled_at")
  private Instant cancelledAt;

  /** Until when an unpaid booking holds its slot; {@code null} once paid or cancelled. */
  @Column(name = "hold_expires_at")
  private Instant holdExpiresAt;

  /** A cancellation racing with a payment confirmation fails instead of losing an update. */
  @Version
  @Column(nullable = false)
  private long version;

  protected Booking() {
    // for JPA
  }

  public Booking(
      User customer,
      StaffMember staff,
      ServiceOffering service,
      Instant startAt,
      Instant endAt,
      BigDecimal price,
      String currency,
      Instant holdExpiresAt) {
    if (!startAt.isBefore(endAt)) {
      throw new IllegalArgumentException("startAt must be before endAt");
    }
    this.customer = customer;
    this.staff = staff;
    this.service = service;
    this.startAt = startAt;
    this.endAt = endAt;
    this.price = price;
    this.currency = currency;
    this.status = BookingStatus.PENDING_PAYMENT;
    this.holdExpiresAt = holdExpiresAt;
  }

  public boolean isHoldExpired(Instant now) {
    return status == BookingStatus.PENDING_PAYMENT && !holdExpiresAt.isAfter(now);
  }

  /** Keeps the slot while a checkout page is open; a hold is never shortened. */
  public void extendHold(Instant until) {
    if (status != BookingStatus.PENDING_PAYMENT) {
      throw new IllegalStateException("Only an unpaid booking holds its slot");
    }
    if (until.isAfter(holdExpiresAt)) {
      this.holdExpiresAt = until;
    }
  }

  /** Records the payment and keeps the slot for good. */
  public void confirm(String paymentReference) {
    if (status != BookingStatus.PENDING_PAYMENT) {
      throw new IllegalStateException("A " + status + " booking cannot be confirmed");
    }
    this.status = BookingStatus.CONFIRMED;
    this.paymentId = paymentReference;
    this.holdExpiresAt = null;
  }

  /** Only bookings that are still pending or confirmed can be cancelled. */
  public boolean isCancellable() {
    return status == BookingStatus.PENDING_PAYMENT || status == BookingStatus.CONFIRMED;
  }

  /** Frees the slot. Callers check {@link #isCancellable()} first to report a clear error. */
  public void cancel(Instant now) {
    if (!isCancellable()) {
      throw new IllegalStateException("A " + status + " booking cannot be cancelled");
    }
    this.status = BookingStatus.CANCELLED;
    this.cancelledAt = now;
    this.holdExpiresAt = null;
  }

  public Long getId() {
    return id;
  }

  public User getCustomer() {
    return customer;
  }

  public StaffMember getStaff() {
    return staff;
  }

  public ServiceOffering getService() {
    return service;
  }

  public Instant getStartAt() {
    return startAt;
  }

  public Instant getEndAt() {
    return endAt;
  }

  public BigDecimal getPrice() {
    return price;
  }

  public String getCurrency() {
    return currency;
  }

  public BookingStatus getStatus() {
    return status;
  }

  public String getPaymentId() {
    return paymentId;
  }

  public Instant getCreatedAt() {
    return createdAt;
  }

  public Instant getCancelledAt() {
    return cancelledAt;
  }

  public Instant getHoldExpiresAt() {
    return holdExpiresAt;
  }
}
