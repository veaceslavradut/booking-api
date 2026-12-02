package dev.radut.booking.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.time.Instant;
import org.hibernate.annotations.CreationTimestamp;

/**
 * Something a customer can book, such as "Haircut, 45 minutes, 30.00". Deactivated instead of
 * deleted, because bookings keep referring to it.
 */
@Entity
@Table(name = "service_offerings")
public class ServiceOffering {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @Column(nullable = false, length = 100)
  private String name;

  @Column(length = 1000)
  private String description;

  @Column(name = "duration_minutes", nullable = false)
  private int durationMinutes;

  @Column(nullable = false, precision = 10, scale = 2)
  private BigDecimal price;

  @Column(nullable = false)
  private boolean active = true;

  @CreationTimestamp
  @Column(name = "created_at", nullable = false, updatable = false)
  private Instant createdAt;

  /** Concurrent admin edits fail with 409 instead of silently overwriting each other. */
  @Version
  @Column(nullable = false)
  private long version;

  protected ServiceOffering() {
    // for JPA
  }

  public ServiceOffering(String name, String description, int durationMinutes, BigDecimal price) {
    update(name, description, durationMinutes, price, true);
  }

  public final void update(
      String name, String description, int durationMinutes, BigDecimal price, boolean active) {
    this.name = name;
    this.description = description;
    this.durationMinutes = durationMinutes;
    this.price = price;
    this.active = active;
  }

  public void deactivate() {
    this.active = false;
  }

  public Long getId() {
    return id;
  }

  public String getName() {
    return name;
  }

  public String getDescription() {
    return description;
  }

  public int getDurationMinutes() {
    return durationMinutes;
  }

  public BigDecimal getPrice() {
    return price;
  }

  public boolean isActive() {
    return active;
  }

  public Instant getCreatedAt() {
    return createdAt;
  }
}
