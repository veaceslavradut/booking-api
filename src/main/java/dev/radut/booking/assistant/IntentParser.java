package dev.radut.booking.assistant;

/** Turns a free-text booking request into a {@link BookingIntent}. */
public interface IntentParser {

  /** Short name of the parser, returned to clients so they can see how a request was read. */
  String name();

  /**
   * @throws RuntimeException if the parser cannot run (for example, the AI provider is down); the
   *     caller then falls back to another parser
   */
  BookingIntent parse(String text, IntentContext context);
}
