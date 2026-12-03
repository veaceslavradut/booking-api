package dev.radut.booking.service;

import dev.radut.booking.exception.InvalidRequestException;
import java.util.Set;
import java.util.TreeSet;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

/**
 * Whitelist for the {@code sort} query parameter, so clients can only sort by documented fields and
 * the API does not depend on internal entity property names.
 */
final class SortableFields {

  private SortableFields() {}

  static void require(Pageable pageable, Set<String> allowed) {
    for (Sort.Order order : pageable.getSort()) {
      if (!allowed.contains(order.getProperty())) {
        // Not echoed back, so user input is never reflected into responses.
        throw new InvalidRequestException(
            "Unknown sort field. Allowed fields: " + String.join(", ", new TreeSet<>(allowed)));
      }
    }
  }
}
