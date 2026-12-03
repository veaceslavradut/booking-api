package dev.radut.booking.service;

import java.sql.SQLException;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;

/** Tells which database constraint a failed write violated. */
final class ConstraintViolations {

  /** SQLSTATE of a PostgreSQL exclusion constraint violation. */
  private static final String EXCLUSION_VIOLATION = "23P01";

  private ConstraintViolations() {}

  /** For unique, foreign key and check constraints, whose names Hibernate extracts. */
  static boolean violates(DataIntegrityViolationException e, String constraintName) {
    return e.getCause() instanceof ConstraintViolationException violation
        && constraintName.equalsIgnoreCase(violation.getConstraintName());
  }

  /**
   * Hibernate does not extract constraint names for exclusion constraints, so they are recognised
   * by their SQLSTATE, which does not depend on the server's message language.
   */
  static boolean violatesExclusion(DataIntegrityViolationException e) {
    for (Throwable cause = e; cause != null; cause = cause.getCause()) {
      if (cause instanceof SQLException sql && EXCLUSION_VIOLATION.equals(sql.getSQLState())) {
        return true;
      }
    }
    return false;
  }
}
