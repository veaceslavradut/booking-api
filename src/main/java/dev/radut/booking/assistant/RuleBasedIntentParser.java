package dev.radut.booking.assistant;

import java.time.DateTimeException;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.Month;
import java.time.temporal.TemporalAdjusters;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Understands simple English requests without any external service, e.g. "Haircut on Friday after
 * 6pm with Anna". It is the fallback when no AI provider is configured or the provider fails.
 *
 * <p>Recognised: catalog service and staff names; today, tomorrow, weekdays (the next one,
 * including today), ISO dates and "12 December"; "after/from", "before/until/by" and "at" with
 * times such as 6pm, 18:00 or 6:30 pm; morning, afternoon and evening. A time without am/pm between
 * 1 and 7 is read as afternoon, because nobody books a haircut at 6 in the morning.
 */
public class RuleBasedIntentParser implements IntentParser {

  /** A time, unless a month follows: "from 12 December" is a date, not noon. */
  private static final String TIME =
      "(\\d{1,2})(?::(\\d{2}))?\\s*(am|pm)?\\b"
          + "(?!\\s*(?:of\\s+)?(?:jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]*\\b)";

  private static final Pattern AFTER =
      Pattern.compile("\\b(?:after|from|since|not before)\\s+" + TIME);
  private static final Pattern BEFORE =
      Pattern.compile("\\b(?:before|until|till|by|not after)\\s+" + TIME);
  private static final Pattern AT = Pattern.compile("\\bat\\s+" + TIME);
  private static final Pattern ISO_DATE = Pattern.compile("\\b(\\d{4}-\\d{2}-\\d{2})\\b");
  private static final Pattern DAY_MONTH =
      Pattern.compile("\\b(\\d{1,2})(?:st|nd|rd|th)?\\s+(?:of\\s+)?([a-z]{3,9})\\b");
  private static final Pattern MONTH_DAY =
      Pattern.compile("\\b([a-z]{3,9})\\s+(\\d{1,2})(?:st|nd|rd|th)?\\b");
  private static final int LAST_AMBIGUOUS_HOUR = 7;
  private static final int NOON = 12;
  private static final LocalTime EVENING = LocalTime.of(17, 0);

  @Override
  public String name() {
    return "rules";
  }

  @Override
  public BookingIntent parse(String text, IntentContext context) {
    String input = " " + text.toLowerCase(Locale.ROOT).replaceAll("\\s+", " ") + " ";
    LocalTime earliest = time(AFTER, input).or(() -> time(AT, input)).orElse(null);
    LocalTime latest = time(BEFORE, input).orElse(null);
    // "Good morning" is a greeting, not a time of day.
    String withoutGreeting = input.replace("good morning", " ").replace("good evening", " ");
    if (earliest == null && latest == null) {
      if (containsWord(withoutGreeting, "morning")) {
        latest = LocalTime.NOON;
      } else if (containsWord(withoutGreeting, "afternoon")) {
        earliest = LocalTime.NOON;
        latest = EVENING;
      } else if (containsWord(withoutGreeting, "evening")
          || containsWord(withoutGreeting, "tonight")) {
        earliest = EVENING;
      }
    }
    return new BookingIntent(
        bestMatch(input, context.services()),
        staffMatch(input, context.staff()),
        date(input, context.today()),
        earliest,
        latest);
  }

  /** The longest catalog name that occurs in the text, so "Beard trim" wins over "Trim". */
  private static String bestMatch(String input, List<String> names) {
    return names.stream()
        .filter(name -> containsWord(input, name))
        .max(Comparator.comparingInt(String::length))
        .orElse(null);
  }

  /** Staff are usually called by their first name: "with Anna" matches "Anna Popescu". */
  private static String staffMatch(String input, List<String> names) {
    String full = bestMatch(input, names);
    if (full != null) {
      return full;
    }
    return names.stream()
        .filter(name -> containsWord(input, name.split(" ")[0]))
        .findFirst()
        .orElse(null);
  }

  /** Whole words only, also for names with punctuation such as "Manicure (gel)". */
  private static boolean containsWord(String input, String phrase) {
    String needle = phrase.toLowerCase(Locale.ROOT).trim();
    return !needle.isEmpty()
        && Pattern.compile("(?<![\\p{L}\\p{N}])" + Pattern.quote(needle) + "(?![\\p{L}\\p{N}])")
            .matcher(input)
            .find();
  }

  private static LocalDate date(String input, LocalDate today) {
    if (input.contains("day after tomorrow")) {
      return today.plusDays(2);
    }
    if (input.contains("tomorrow")) {
      return today.plusDays(1);
    }
    if (input.contains("today") || input.contains("tonight")) {
      return today;
    }
    Matcher iso = ISO_DATE.matcher(input);
    if (iso.find()) {
      try {
        return LocalDate.parse(iso.group(1));
      } catch (DateTimeException e) {
        return null;
      }
    }
    Optional<LocalDate> calendar =
        dayAndMonth(DAY_MONTH.matcher(input), 1, 2, today)
            .or(() -> dayAndMonth(MONTH_DAY.matcher(input), 2, 1, today));
    return calendar.orElseGet(() -> weekday(input, today));
  }

  /** "Friday" is the next Friday, today included; "next Friday" skips today. */
  private static LocalDate weekday(String input, LocalDate today) {
    for (DayOfWeek day : DayOfWeek.values()) {
      String name = day.name().toLowerCase(Locale.ROOT);
      if (containsWord(input, name) || containsWord(input, name.substring(0, 3))) {
        LocalDate next = today.with(TemporalAdjusters.nextOrSame(day));
        return input.contains("next " + name) && next.equals(today) ? next.plusWeeks(1) : next;
      }
    }
    return null;
  }

  /** "12 December" this year, or next year if that day has passed. */
  private static Optional<LocalDate> dayAndMonth(
      Matcher matcher, int dayGroup, int monthGroup, LocalDate today) {
    while (matcher.find()) {
      Optional<Month> month = month(matcher.group(monthGroup));
      if (month.isEmpty()) {
        continue;
      }
      try {
        LocalDate date =
            LocalDate.of(today.getYear(), month.get(), Integer.parseInt(matcher.group(dayGroup)));
        return Optional.of(date.isBefore(today) ? date.plusYears(1) : date);
      } catch (DateTimeException e) {
        return Optional.empty();
      }
    }
    return Optional.empty();
  }

  private static Optional<Month> month(String word) {
    for (Month month : Month.values()) {
      String name = month.name().toLowerCase(Locale.ROOT);
      if (word.equals(name) || word.length() >= 3 && name.startsWith(word)) {
        return Optional.of(month);
      }
    }
    return Optional.empty();
  }

  /** The first match that is a real time: "after 99, maybe after 5pm" gives 17:00. */
  private static Optional<LocalTime> time(Pattern pattern, String input) {
    Matcher matcher = pattern.matcher(input);
    while (matcher.find()) {
      Optional<LocalTime> time = toTime(matcher);
      if (time.isPresent()) {
        return time;
      }
    }
    return Optional.empty();
  }

  private static Optional<LocalTime> toTime(Matcher matcher) {
    int hour = Integer.parseInt(matcher.group(1));
    int minute = matcher.group(2) == null ? 0 : Integer.parseInt(matcher.group(2));
    String suffix = matcher.group(3);
    if ("pm".equals(suffix) && hour < NOON) {
      hour += NOON;
    } else if ("am".equals(suffix) && hour == NOON) {
      hour = 0;
    } else if (suffix == null && hour >= 1 && hour <= LAST_AMBIGUOUS_HOUR) {
      hour += NOON;
    }
    if (hour > 23 || minute > 59) {
      return Optional.empty();
    }
    return Optional.of(LocalTime.of(hour, minute));
  }
}
