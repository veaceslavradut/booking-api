package dev.radut.booking.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import dev.radut.booking.assistant.AiIntentParser;
import dev.radut.booking.assistant.BookingIntent;
import dev.radut.booking.assistant.IntentContext;
import dev.radut.booking.assistant.RuleBasedIntentParser;
import dev.radut.booking.config.BusinessProperties;
import dev.radut.booking.domain.Role;
import dev.radut.booking.domain.ServiceOffering;
import dev.radut.booking.domain.StaffMember;
import dev.radut.booking.domain.User;
import dev.radut.booking.dto.AssistantResponse;
import dev.radut.booking.exception.InvalidRequestException;
import dev.radut.booking.exception.ResourceNotFoundException;
import dev.radut.booking.exception.TooManyRequestsException;
import dev.radut.booking.repository.ServiceOfferingRepository;
import dev.radut.booking.repository.StaffMemberRepository;
import dev.radut.booking.service.AvailabilityService.DayPlan;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.Period;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class AssistantServiceTest {

  private static final ZoneId CHISINAU = ZoneId.of("Europe/Chisinau");
  // Wednesday 2 December 2026, 08:00 in Chisinau
  private static final Instant NOW = Instant.parse("2026-12-02T06:00:00Z");
  private static final LocalDate TODAY = LocalDate.of(2026, 12, 2);
  private static final LocalDate FRIDAY = LocalDate.of(2026, 12, 4);
  private static final long USER_ID = 3L;

  @Mock private ServiceOfferingRepository serviceRepository;
  @Mock private StaffMemberRepository staffRepository;
  @Mock private AvailabilityService availabilityService;
  @Mock private ObjectProvider<AiIntentParser> aiProvider;
  @Mock private AssistantRateLimiter rateLimiter;

  private final RuleBasedIntentParser rules = new RuleBasedIntentParser();
  private AssistantService assistantService;
  private ServiceOffering haircut;
  private ServiceOffering colouring;
  private StaffMember anna;
  private StaffMember ion;

  @BeforeEach
  void setUp() {
    assistantService =
        new AssistantService(
            serviceRepository,
            staffRepository,
            availabilityService,
            rules,
            rateLimiter,
            aiProvider,
            new BusinessProperties(CHISINAU, Duration.ofMinutes(15), Period.ofDays(30)),
            Clock.fixed(NOW, ZoneOffset.UTC));
    haircut = service(1L, "Haircut");
    colouring = service(2L, "Colouring");
    anna = staff(5L, "Anna Popescu", haircut, colouring);
    ion = staff(6L, "Ion Rusu", haircut);
    lenient()
        .when(serviceRepository.findByActiveTrueOrderByNameAsc())
        .thenReturn(List.of(colouring, haircut));
    lenient().when(staffRepository.findByActiveTrueOrderByIdAsc()).thenReturn(List.of(anna, ion));
  }

  private static ServiceOffering service(long id, String name) {
    var service = new ServiceOffering(name, null, 45, new BigDecimal("30.00"));
    ReflectionTestUtils.setField(service, "id", id);
    return service;
  }

  private static StaffMember staff(long id, String name, ServiceOffering... services) {
    var member = new StaffMember(new User(name + "@example.com", "{bcrypt}hash", name, Role.STAFF));
    ReflectionTestUtils.setField(member, "id", id);
    member.replaceServices(List.of(services));
    return member;
  }

  /** Free 45-minute slots starting at the given local times. */
  private static DayPlan day(LocalDate date, String... starts) {
    List<TimeInterval> free = new ArrayList<>();
    for (String start : starts) {
      Instant from = date.atTime(LocalTime.parse(start)).atZone(CHISINAU).toInstant();
      free.add(new TimeInterval(from, from.plus(Duration.ofMinutes(45))));
    }
    return new DayPlan(null, null, free, free);
  }

  @Test
  void shouldUseRules_whenNoAiIsConfigured() {
    // given
    when(availabilityService.planDay(1L, 5L, FRIDAY))
        .thenReturn(day(FRIDAY, "16:00", "17:00", "18:00", "18:15", "19:30"));

    // when
    AssistantResponse response =
        assistantService.suggest(USER_ID, "Haircut on Friday after 6pm with Anna", null);

    // then
    assertThat(response.interpretedBy()).isEqualTo("rules");
    assertThat(response.interpretation())
        .isEqualTo(
            new AssistantResponse.Interpretation(
                1L, "Haircut", 5L, "Anna Popescu", FRIDAY, LocalTime.of(18, 0), null));
    assertThat(response.suggestions())
        .extracting(s -> s.start().toLocalTime())
        .containsExactly(LocalTime.of(18, 0), LocalTime.of(18, 15), LocalTime.of(19, 30));
    assertThat(response.suggestions().getFirst().start().getOffset())
        .isEqualTo(ZoneOffset.ofHours(2));
  }

  @Test
  void shouldUseAi_andConvertToCallersZone() {
    // given
    AiIntentParser ai = mock(AiIntentParser.class);
    when(aiProvider.getIfAvailable()).thenReturn(ai);
    when(rateLimiter.tryAcquireAiCall()).thenReturn(true);
    when(ai.name()).thenReturn("ai");
    when(ai.parse(eq("Stylist Ion, haircut, Friday 10ish"), any(IntentContext.class)))
        .thenReturn(new BookingIntent("haircut", "Ion", FRIDAY, LocalTime.of(10, 0), null));
    when(availabilityService.planDay(1L, 6L, FRIDAY)).thenReturn(day(FRIDAY, "09:00", "10:00"));

    // when
    AssistantResponse response =
        assistantService.suggest(USER_ID, "Stylist Ion, haircut, Friday 10ish", "Europe/London");

    // then
    assertThat(response.interpretedBy()).isEqualTo("ai");
    assertThat(response.interpretation().staffName()).isEqualTo("Ion Rusu");
    assertThat(response.suggestions())
        .singleElement()
        .satisfies(
            s -> {
              assertThat(s.staffId()).isEqualTo(6L);
              assertThat(s.start().toLocalTime()).isEqualTo(LocalTime.of(8, 0));
              assertThat(s.start().getOffset()).isEqualTo(ZoneOffset.UTC);
            });
  }

  @Test
  void shouldFallBackToRules_whenAiFails() {
    // given
    AiIntentParser ai = mock(AiIntentParser.class);
    when(aiProvider.getIfAvailable()).thenReturn(ai);
    when(rateLimiter.tryAcquireAiCall()).thenReturn(true);
    when(ai.parse(any(), any())).thenThrow(new IllegalStateException("rate limited"));
    when(availabilityService.planDay(eq(1L), anyLong(), eq(FRIDAY)))
        .thenReturn(day(FRIDAY, "10:00"));

    // when
    AssistantResponse response = assistantService.suggest(USER_ID, "haircut on friday", null);

    // then
    assertThat(response.interpretedBy()).isEqualTo("rules");
    assertThat(response.suggestions()).hasSize(2);
  }

  @Test
  void shouldSearchTheNextWeek_acrossAllProviders_whenNoDayOrStaffIsGiven() {
    // given: nothing today and tomorrow, then many slots every day
    when(availabilityService.planDay(eq(1L), anyLong(), any(LocalDate.class)))
        .thenAnswer(
            call -> {
              LocalDate date = call.getArgument(2);
              return date.isAfter(TODAY.plusDays(1))
                  ? day(date, "09:00", "10:00", "11:00", "12:00")
                  : day(date);
            });

    // when
    AssistantResponse response = assistantService.suggest(USER_ID, "I need a haircut", null);

    // then: two staff x four slots on Friday, then the rest of Saturday, sorted by time
    assertThat(response.suggestions()).hasSize(AssistantService.MAX_SUGGESTIONS);
    assertThat(response.suggestions().get(0).start().toLocalDate()).isEqualTo(FRIDAY);
    assertThat(response.suggestions().get(0).start())
        .isEqualTo(response.suggestions().get(1).start());
    assertThat(response.suggestions().get(9).start().toLocalDate()).isEqualTo(FRIDAY.plusDays(1));
    verify(availabilityService, never()).planDay(eq(1L), anyLong(), eq(FRIDAY.plusDays(2)));
  }

  @Test
  void shouldAskForService_whenNoneIsRecognised() {
    // when
    AssistantResponse response =
        assistantService.suggest(USER_ID, "something nice on Friday", null);

    // then
    assertThat(response.message())
        .isEqualTo("Which service would you like? We offer: Colouring, Haircut");
    assertThat(response.suggestions()).isEmpty();
  }

  @Test
  void shouldExplain_whenStaffDoesNotProvideTheService() {
    // when
    AssistantResponse response = assistantService.suggest(USER_ID, "colouring with Ion", null);

    // then
    assertThat(response.message())
        .isEqualTo("Ion Rusu does not provide Colouring. It is provided by: Anna Popescu");
  }

  @Test
  void shouldListTeam_whenAiNamesUnknownStaff() {
    // given
    AiIntentParser ai = mock(AiIntentParser.class);
    when(aiProvider.getIfAvailable()).thenReturn(ai);
    when(rateLimiter.tryAcquireAiCall()).thenReturn(true);
    when(ai.parse(any(), any()))
        .thenReturn(new BookingIntent("Haircut", "Maria", null, null, null));

    // when
    AssistantResponse response = assistantService.suggest(USER_ID, "haircut with Maria", null);

    // then
    assertThat(response.message())
        .isEqualTo("We could not find that staff member. Our team: Anna Popescu, Ion Rusu");
  }

  @Test
  void shouldRejectDatesOutsideTheBookingHorizon() {
    // when
    AssistantResponse response = assistantService.suggest(USER_ID, "haircut on 2027-03-01", null);

    // then
    assertThat(response.message()).isEqualTo("We can book from 2026-12-02 to 2027-01-01.");
    assertThat(response.interpretation().date()).isEqualTo(LocalDate.of(2027, 3, 1));
  }

  @Test
  void shouldSayNothingMatches_whenWindowExcludesEverySlot() {
    // given: 16:30 + 45 minutes ends after 17:00
    when(availabilityService.planDay(eq(1L), anyLong(), eq(FRIDAY)))
        .thenReturn(day(FRIDAY, "11:00", "16:30"));

    // when
    AssistantResponse response =
        assistantService.suggest(USER_ID, "haircut on friday after 2pm before 5pm", null);

    // then
    assertThat(response.suggestions()).isEmpty();
    assertThat(response.message()).startsWith("No free slots match");
  }

  @Test
  void shouldRejectUnknownTimeZone() {
    assertThatThrownBy(() -> assistantService.suggest(USER_ID, "haircut", "Mars/Olympus"))
        .isInstanceOf(InvalidRequestException.class);
  }

  @Test
  void shouldNotGuess_whenTwoStaffShareTheFirstName() {
    // given
    AiIntentParser ai = mock(AiIntentParser.class);
    when(aiProvider.getIfAvailable()).thenReturn(ai);
    when(rateLimiter.tryAcquireAiCall()).thenReturn(true);
    when(ai.parse(any(), any())).thenReturn(new BookingIntent("Haircut", "Anna", null, null, null));
    StaffMember otherAnna = staff(7L, "Anna Rusu", haircut);
    when(staffRepository.findByActiveTrueOrderByIdAsc()).thenReturn(List.of(anna, ion, otherAnna));

    // when
    AssistantResponse response = assistantService.suggest(USER_ID, "haircut with Anna", null);

    // then
    assertThat(response.message()).startsWith("We could not find that staff member");
  }

  @Test
  void shouldSkipStaff_whoWasDeactivatedAfterTheCatalogWasRead() {
    // given
    when(availabilityService.planDay(1L, 5L, FRIDAY))
        .thenThrow(new ResourceNotFoundException("Staff member", 5L));
    when(availabilityService.planDay(1L, 6L, FRIDAY)).thenReturn(day(FRIDAY, "10:00"));

    // when
    AssistantResponse response = assistantService.suggest(USER_ID, "haircut on friday", null);

    // then
    assertThat(response.suggestions()).singleElement().extracting(s -> s.staffId()).isEqualTo(6L);
  }

  @Test
  void shouldStop_whenRateLimitIsReached() {
    // given
    doThrow(new TooManyRequestsException("slow down")).when(rateLimiter).acquire(USER_ID);

    // when / then
    assertThatThrownBy(() -> assistantService.suggest(USER_ID, "haircut", null))
        .isInstanceOf(TooManyRequestsException.class);
    verify(serviceRepository, never()).findByActiveTrueOrderByNameAsc();
  }

  @Test
  void shouldUseRules_whenSharedAiBudgetIsSpent() {
    // given
    AiIntentParser ai = mock(AiIntentParser.class);
    when(aiProvider.getIfAvailable()).thenReturn(ai);
    when(rateLimiter.tryAcquireAiCall()).thenReturn(false);
    when(availabilityService.planDay(eq(1L), anyLong(), eq(FRIDAY)))
        .thenReturn(day(FRIDAY, "10:00"));

    // when
    AssistantResponse response = assistantService.suggest(USER_ID, "haircut on friday", null);

    // then
    assertThat(response.interpretedBy()).isEqualTo("rules");
    verifyNoInteractions(ai);
  }
}
