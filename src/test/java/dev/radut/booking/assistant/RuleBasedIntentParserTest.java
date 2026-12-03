package dev.radut.booking.assistant;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class RuleBasedIntentParserTest {

  // A Wednesday
  private static final LocalDate TODAY = LocalDate.of(2026, 12, 2);
  private static final IntentContext CONTEXT =
      new IntentContext(
          TODAY,
          ZoneId.of("Europe/Chisinau"),
          List.of("Haircut", "Beard trim", "Colouring"),
          List.of("Anna Popescu", "Ion Rusu"));

  private final RuleBasedIntentParser parser = new RuleBasedIntentParser();

  private BookingIntent parse(String text) {
    return parser.parse(text, CONTEXT);
  }

  @Test
  void shouldReadTheExampleFromTheSpec() {
    // when
    BookingIntent intent = parse("Haircut on Friday after 6pm with Anna");

    // then
    assertThat(intent)
        .isEqualTo(
            new BookingIntent(
                "Haircut", "Anna Popescu", LocalDate.of(2026, 12, 4), LocalTime.of(18, 0), null));
  }

  @Test
  void shouldPreferLongestServiceName_andMatchFullStaffName() {
    // when
    BookingIntent intent = parse("a BEARD TRIM with ion rusu please");

    // then
    assertThat(intent.service()).isEqualTo("Beard trim");
    assertThat(intent.staff()).isEqualTo("Ion Rusu");
  }

  @ParameterizedTest
  @CsvSource({
    "haircut today, 2026-12-02",
    "haircut tonight, 2026-12-02",
    "haircut tomorrow, 2026-12-03",
    "haircut the day after tomorrow, 2026-12-04",
    "haircut on wednesday, 2026-12-02",
    "haircut next wednesday, 2026-12-09",
    "haircut on mon, 2026-12-07",
    "haircut on 2026-12-24, 2026-12-24",
    "haircut on 12 December, 2026-12-12",
    "haircut on December 12th, 2026-12-12",
    "haircut on 1 jan, 2027-01-01"
  })
  void shouldResolveDates(String text, LocalDate expected) {
    assertThat(parse(text).date()).isEqualTo(expected);
  }

  @ParameterizedTest
  @CsvSource(
      nullValues = "-",
      value = {
        "haircut after 6pm, 18:00, -",
        "haircut after 18:30, 18:30, -",
        "haircut from 9am, 09:00, -",
        "haircut after 6, 18:00, -",
        "haircut at 10:15, 10:15, -",
        "haircut before 3pm, -, 15:00",
        "haircut after 10am before 1pm, 10:00, 13:00",
        "haircut until 12am, -, 00:00",
        "haircut in the morning, -, 12:00",
        "haircut in the afternoon, 12:00, 17:00",
        "haircut in the evening, 17:00, -",
        "haircut after 25pm, -, -",
        "haircut after 99 or after 5pm, 17:00, -",
        "haircut from 12 December, -, -",
        "haircut by 5 January, -, -",
        "haircut at 20 dec at 11, 11:00, -",
        "good morning! haircut after 4pm, 16:00, -",
        "good morning! haircut please, -, -"
      })
  void shouldResolveTimes(String text, LocalTime earliest, LocalTime latest) {
    // when
    BookingIntent intent = parse(text);

    // then
    assertThat(intent.earliest()).isEqualTo(earliest);
    assertThat(intent.latest()).isEqualTo(latest);
  }

  @Test
  void shouldLeaveEverythingEmpty_whenNothingIsRecognised() {
    assertThat(parse("hello, can you help me?")).isEqualTo(BookingIntent.empty());
  }

  @Test
  void shouldNotMatchNamesInsideOtherWords() {
    // "Anna" inside "Annabel" is not Anna
    assertThat(parse("haircut like Annabel's").staff()).isNull();
  }

  @Test
  void shouldIgnoreImpossibleDates() {
    assertThat(parse("haircut on 2026-02-30").date()).isNull();
    assertThat(parse("haircut on 31 November").date()).isNull();
  }

  @Test
  void shouldReadDate_whenItFollowsATimeKeyword() {
    assertThat(parse("haircut from 12 December").date()).isEqualTo(LocalDate.of(2026, 12, 12));
  }

  @Test
  void shouldMatchNamesWithPunctuation() {
    // given
    var context =
        new IntentContext(
            TODAY, ZoneId.of("Europe/Chisinau"), List.of("Manicure (gel)"), List.of());

    // when / then
    assertThat(parser.parse("a manicure (gel) tomorrow", context).service())
        .isEqualTo("Manicure (gel)");
  }
}
