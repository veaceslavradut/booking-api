package dev.radut.booking.service;

import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;

/** Tells which database constraint a failed write violated. */
final class ConstraintViolations {

  private ConstraintViolations() {}

  static boolean violates(DataIntegrityViolationException e, String constraintName) {
    return e.getCause() instanceof ConstraintViolationException violation
        && constraintName.equalsIgnoreCase(violation.getConstraintName());
  }
}
