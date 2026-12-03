package dev.radut.booking.service;

import dev.radut.booking.assistant.AiIntentParser;
import dev.radut.booking.assistant.BookingIntent;
import dev.radut.booking.assistant.IntentContext;
import dev.radut.booking.assistant.RuleBasedIntentParser;
import dev.radut.booking.config.BusinessProperties;
import dev.radut.booking.domain.ServiceOffering;
import dev.radut.booking.domain.StaffMember;
import dev.radut.booking.dto.AssistantResponse;
import dev.radut.booking.dto.AssistantResponse.Interpretation;
import dev.radut.booking.dto.AssistantResponse.Suggestion;
import dev.radut.booking.exception.InvalidRequestException;
import dev.radut.booking.exception.ResourceNotFoundException;
import dev.radut.booking.repository.ServiceOfferingRepository;
import dev.radut.booking.repository.StaffMemberRepository;
import java.time.Clock;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

/**
 * The smart booking assistant: reads a free-text request and suggests matching free slots.
 *
 * <p>Claude reads the request when an API key is configured; if it is not, or the call fails for
 * any reason, the rule-based parser does. The endpoint therefore never fails because of the AI
 * provider. Whatever a parser returns is only used to select from the catalog, and the slots come
 * from the same calculation as {@code GET /api/availability}.
 *
 * <p>Deliberately not transactional: the AI call can take seconds and must not hold a database
 * connection. The catalog and each day's slots are read in their own short transactions.
 */
@Service
public class AssistantService {

  static final int MAX_SUGGESTIONS = 10;
  static final int SEARCH_DAYS = 7;

  private static final Logger LOG = LoggerFactory.getLogger(AssistantService.class);

  private final ServiceOfferingRepository serviceRepository;
  private final StaffMemberRepository staffRepository;
  private final AvailabilityService availabilityService;
  private final RuleBasedIntentParser rules;
  private final AssistantRateLimiter rateLimiter;
  private final ObjectProvider<AiIntentParser> ai;
  private final BusinessProperties business;
  private final Clock clock;

  public AssistantService(
      ServiceOfferingRepository serviceRepository,
      StaffMemberRepository staffRepository,
      AvailabilityService availabilityService,
      RuleBasedIntentParser rules,
      AssistantRateLimiter rateLimiter,
      ObjectProvider<AiIntentParser> ai,
      BusinessProperties business,
      Clock clock) {
    this.serviceRepository = serviceRepository;
    this.staffRepository = staffRepository;
    this.availabilityService = availabilityService;
    this.rules = rules;
    this.rateLimiter = rateLimiter;
    this.ai = ai;
    this.business = business;
    this.clock = clock;
  }

  /**
   * @param userId the caller, for the rate limit
   * @param timeZone IANA zone for the suggested times, or {@code null} for the business zone
   * @throws InvalidRequestException if the time zone is unknown
   * @throws dev.radut.booking.exception.TooManyRequestsException if the caller asks too often
   */
  public AssistantResponse suggest(long userId, String message, String timeZone) {
    ZoneId displayZone = displayZone(timeZone);
    rateLimiter.acquire(userId);
    ZoneId zone = business.timeZone();
    List<ServiceOffering> services = serviceRepository.findByActiveTrueOrderByNameAsc();
    List<StaffMember> staff = staffRepository.findByActiveTrueOrderByIdAsc();
    IntentContext context =
        new IntentContext(
            LocalDate.now(clock.withZone(zone)),
            zone,
            services.stream().map(ServiceOffering::getName).toList(),
            staff.stream().map(AssistantService::staffName).toList());

    AiIntentParser aiParser = ai.getIfAvailable();
    BookingIntent intent = null;
    if (aiParser != null && rateLimiter.tryAcquireAiCall()) {
      intent = tryAi(aiParser, message, context);
    }
    String parserName = intent == null ? rules.name() : aiParser.name();
    if (intent == null) {
      intent = rules.parse(message, context);
    }
    // Today again: the AI call may have taken long enough to cross midnight.
    LocalDate today = LocalDate.now(clock.withZone(zone));
    return new Search(parserName, intent, services, staff, today, displayZone).run();
  }

  /** Any AI failure (timeout, rate limit, malformed answer) means: use the rules instead. */
  @SuppressWarnings("PMD.AvoidCatchingGenericException")
  private static BookingIntent tryAi(AiIntentParser parser, String message, IntentContext context) {
    try {
      return parser.parse(message, context);
    } catch (RuntimeException e) {
      LOG.warn("AI parser failed, using rule-based parser: {}", e.getClass().getSimpleName());
      LOG.debug("AI parser failure", e);
      return null;
    }
  }

  /** One request being answered; keeps the many small steps readable. */
  private final class Search {

    private final String parserName;
    private final BookingIntent intent;
    private final List<ServiceOffering> services;
    private final List<StaffMember> staff;
    private final LocalDate today;
    private final ZoneId displayZone;

    private ServiceOffering service;
    private StaffMember staffMember;

    Search(
        String parserName,
        BookingIntent intent,
        List<ServiceOffering> services,
        List<StaffMember> staff,
        LocalDate today,
        ZoneId displayZone) {
      this.parserName = parserName;
      this.intent = intent;
      this.services = services;
      this.staff = staff;
      this.today = today;
      this.displayZone = displayZone;
    }

    AssistantResponse run() {
      service = match(services, intent.service(), ServiceOffering::getName).orElse(null);
      if (service == null) {
        return answer(
            "Which service would you like? We offer: " + names(services, ServiceOffering::getName),
            List.of());
      }
      if (intent.staff() != null) {
        staffMember = match(staff, intent.staff(), AssistantService::staffName).orElse(null);
        if (staffMember == null) {
          return answer(
              "We could not find that staff member. Our team: "
                  + names(staff, AssistantService::staffName),
              List.of());
        }
        if (!provides(staffMember, service)) {
          return answer(
              staffName(staffMember)
                  + " does not provide "
                  + service.getName()
                  + ". It is provided by: "
                  + names(providers(), AssistantService::staffName),
              List.of());
        }
      }
      LocalDate last = today.plus(business.bookingHorizon());
      if (intent.date() != null && (intent.date().isBefore(today) || intent.date().isAfter(last))) {
        return answer("We can book from " + today + " to " + last + ".", List.of());
      }
      List<Suggestion> suggestions = findSlots(last);
      return answer(
          suggestions.isEmpty()
              ? "No free slots match your request. Try another day or time."
              : "Here are the first free slots that match your request.",
          suggestions);
    }

    private List<Suggestion> findSlots(LocalDate last) {
      List<StaffMember> candidates = staffMember != null ? List.of(staffMember) : providers();
      List<LocalDate> days =
          intent.date() != null
              ? List.of(intent.date())
              : Stream.iterate(today, day -> !day.isAfter(last), day -> day.plusDays(1))
                  .limit(SEARCH_DAYS)
                  .toList();
      List<Suggestion> found = new ArrayList<>();
      for (LocalDate day : days) {
        candidates.stream()
            .flatMap(member -> slotsOf(member, day))
            .sorted(Comparator.comparing(Suggestion::start))
            .limit(MAX_SUGGESTIONS - found.size())
            .forEach(found::add);
        if (found.size() >= MAX_SUGGESTIONS) {
          break;
        }
      }
      return found;
    }

    private Stream<Suggestion> slotsOf(StaffMember member, LocalDate day) {
      ZoneId zone = business.timeZone();
      List<TimeInterval> free;
      try {
        free = availabilityService.planDay(service.getId(), member.getId(), day).free();
      } catch (InvalidRequestException | ResourceNotFoundException e) {
        // Deactivated or changed since the catalog was read: skip, the request itself is fine.
        return Stream.empty();
      }
      return free.stream()
          .filter(
              slot -> {
                LocalTime start = slot.start().atZone(zone).toLocalTime();
                LocalTime end = slot.end().atZone(zone).toLocalTime();
                return (intent.earliest() == null || !start.isBefore(intent.earliest()))
                    && (intent.latest() == null || !end.isAfter(intent.latest()));
              })
          .map(
              slot ->
                  new Suggestion(
                      service.getId(),
                      member.getId(),
                      staffName(member),
                      OffsetDateTime.ofInstant(slot.start(), displayZone),
                      OffsetDateTime.ofInstant(slot.end(), displayZone)));
    }

    private List<StaffMember> providers() {
      return staff.stream().filter(member -> provides(member, service)).toList();
    }

    private AssistantResponse answer(String message, List<Suggestion> suggestions) {
      return new AssistantResponse(
          parserName,
          new Interpretation(
              service == null ? null : service.getId(),
              service == null ? null : service.getName(),
              staffMember == null ? null : staffMember.getId(),
              staffMember == null ? null : staffName(staffMember),
              intent.date(),
              intent.earliest(),
              intent.latest()),
          message,
          suggestions);
    }
  }

  /**
   * The exact name (ignoring case), or else a first-name match if exactly one item has it ("Anna"
   * for "Anna Popescu"). Both parsers return catalog names, so anything looser would only guess;
   * the customer is asked instead.
   */
  private static <T> Optional<T> match(List<T> items, String wanted, Function<T, String> name) {
    if (wanted == null || wanted.isBlank()) {
      return Optional.empty();
    }
    String needle = wanted.trim().toLowerCase(Locale.ROOT);
    Function<T, String> lower = item -> name.apply(item).toLowerCase(Locale.ROOT);
    Optional<T> exact = items.stream().filter(item -> lower.apply(item).equals(needle)).findFirst();
    if (exact.isPresent() || needle.contains(" ")) {
      return exact;
    }
    List<T> byFirstWord =
        items.stream().filter(item -> lower.apply(item).split(" ")[0].equals(needle)).toList();
    return byFirstWord.size() == 1 ? Optional.of(byFirstWord.getFirst()) : Optional.empty();
  }

  private static boolean provides(StaffMember member, ServiceOffering service) {
    return member.getServices().stream().anyMatch(s -> s.getId().equals(service.getId()));
  }

  private static String staffName(StaffMember member) {
    return member.getUser().getFullName();
  }

  private static <T> String names(List<T> items, Function<T, String> name) {
    return items.isEmpty() ? "(none yet)" : String.join(", ", items.stream().map(name).toList());
  }

  /** The raw input is not echoed back: it is unbounded user text. */
  private ZoneId displayZone(String timeZone) {
    if (timeZone == null || timeZone.isBlank()) {
      return business.timeZone();
    }
    try {
      return ZoneId.of(timeZone);
    } catch (DateTimeException e) {
      throw new InvalidRequestException(
          "Unknown time zone; use an IANA id such as Europe/Chisinau", e);
    }
  }
}
