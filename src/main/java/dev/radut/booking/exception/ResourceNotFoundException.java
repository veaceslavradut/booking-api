package dev.radut.booking.exception;

/** A requested resource does not exist (or is not visible to the caller). */
public class ResourceNotFoundException extends RuntimeException {

  public ResourceNotFoundException(String resource, Object id) {
    super(resource + " " + id + " not found");
  }
}
