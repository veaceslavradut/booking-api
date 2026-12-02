package dev.radut.booking.domain;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.hibernate.annotations.CreationTimestamp;

/** A bookable person: a user account plus the services they provide and their weekly hours. */
@Entity
@Table(name = "staff_members")
public class StaffMember {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @OneToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "user_id", nullable = false, unique = true)
  private User user;

  @Column(nullable = false)
  private boolean active = true;

  @ManyToMany
  @JoinTable(
      name = "staff_services",
      joinColumns = @JoinColumn(name = "staff_id"),
      inverseJoinColumns = @JoinColumn(name = "service_id"))
  private final Set<ServiceOffering> services = new HashSet<>();

  @OneToMany(mappedBy = "staff", cascade = CascadeType.ALL, orphanRemoval = true)
  private final List<WorkingHours> workingHours = new ArrayList<>();

  @CreationTimestamp
  @Column(name = "created_at", nullable = false, updatable = false)
  private Instant createdAt;

  /** Concurrent admin edits fail with 409 instead of silently overwriting each other. */
  @Version
  @Column(nullable = false)
  private long version;

  protected StaffMember() {
    // for JPA
  }

  public StaffMember(User user) {
    this.user = user;
  }

  public void replaceServices(Collection<ServiceOffering> newServices) {
    services.clear();
    services.addAll(newServices);
  }

  /**
   * Replaces the weekly schedule. Existing rows are updated in place rather than deleted and
   * re-inserted: Hibernate flushes inserts before deletes, so re-adding a day would briefly violate
   * the one-interval-per-day unique constraint.
   */
  public void replaceWorkingHours(Map<DayOfWeek, TimeRange> schedule) {
    workingHours.removeIf(hours -> !schedule.containsKey(hours.getDayOfWeek()));
    schedule.forEach(
        (day, range) ->
            workingHours.stream()
                .filter(hours -> hours.getDayOfWeek() == day)
                .findFirst()
                .ifPresentOrElse(
                    hours -> hours.changeTimes(range.start(), range.end()),
                    () ->
                        workingHours.add(new WorkingHours(this, day, range.start(), range.end()))));
  }

  public void activate() {
    this.active = true;
  }

  public void deactivate() {
    this.active = false;
  }

  public Long getId() {
    return id;
  }

  public User getUser() {
    return user;
  }

  public boolean isActive() {
    return active;
  }

  public Set<ServiceOffering> getServices() {
    return Collections.unmodifiableSet(services);
  }

  public List<WorkingHours> getWorkingHours() {
    return Collections.unmodifiableList(workingHours);
  }

  public Instant getCreatedAt() {
    return createdAt;
  }

  /** A start and end time on the same day; the start must come first. */
  public record TimeRange(LocalTime start, LocalTime end) {

    public TimeRange {
      if (!start.isBefore(end)) {
        throw new IllegalArgumentException("start must be before end");
      }
    }
  }
}
