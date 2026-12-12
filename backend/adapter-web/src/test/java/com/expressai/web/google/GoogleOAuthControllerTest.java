package com.expressai.web.google;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.expressai.application.port.in.AnnounceChannelUseCase;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.GoogleOAuthClient;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.application.port.out.IntegrationRepository;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Integration;
import com.expressai.domain.entity.Integration.OAuthTokens;
import com.expressai.domain.enums.Connection;
import com.expressai.domain.enums.IntegrationType;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.IntegrationId;
import com.expressai.domain.id.UserId;
import com.expressai.web.error.RestExceptionHandler;
import com.expressai.web.security.AuthenticatedUser;
import com.expressai.web.security.CurrentUserArgumentResolver;
import com.expressai.web.security.WebMvcConfig;
import com.expressai.web.security.WebSecurityConfig;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = GoogleOAuthController.class)
@Import({WebSecurityConfig.class, RestExceptionHandler.class, WebMvcConfig.class,
    CurrentUserArgumentResolver.class})
@TestPropertySource(properties = "expressai.app.base-url=https://app.test")
class GoogleOAuthControllerTest {

  private static final UserId USER = UserId.of("u_alice");
  private static final Instant NOW = Instant.parse("2026-04-29T10:00:00Z");

  @Autowired MockMvc mvc;

  private static final String CALENDAR = "https://www.googleapis.com/auth/calendar";
  private static final String GMAIL = "https://www.googleapis.com/auth/gmail.send";

  @MockitoBean GoogleOAuthClient googleOAuthClient;
  @MockitoBean BotRepository botRepository;
  @MockitoBean IntegrationRepository integrationRepository;
  @MockitoBean IdGenerator idGenerator;
  @MockitoBean AnnounceChannelUseCase announceChannel;
  @MockitoBean com.expressai.application.port.out.CalendarGateway calendarGateway;
  @MockitoBean AuthenticationManager authenticationManager;
  @MockitoBean UserDetailsService userDetailsService;

  @BeforeEach
  void authenticate() {
    AuthenticatedUser principal = new AuthenticatedUser(
        USER, "alice@example.com", "$h", true, List.of());
    SecurityContext ctx = SecurityContextHolder.createEmptyContext();
    ctx.setAuthentication(new UsernamePasswordAuthenticationToken(principal, null, List.of()));
    SecurityContextHolder.setContext(ctx);
  }

  @Test
  void authorizeRedirectsToGoogleWithTheOwnersEmailAsLoginHint() throws Exception {
    Bot bot = Bot.create(BotId.of("b_1"), USER, "Bot", "p", NOW);
    when(botRepository.findById(BotId.of("b_1"))).thenReturn(Optional.of(bot));
    when(googleOAuthClient.buildAuthorizationUrl(
        any(), org.mockito.ArgumentMatchers.eq("https://app.test/api/google/callback"),
        org.mockito.ArgumentMatchers.eq("alice@example.com")))
        .thenReturn("https://accounts.google.test/auth?...&state=ENCODED");

    mvc.perform(get("/api/google/authorize")
            .param("botId", "b_1")
            .param("type", "GOOGLE")
            .param("returnTo", "ASSISTANT"))
        .andExpect(status().isFound())
        .andExpect(header().string("Location", Matchers.containsString("accounts.google.test")));
  }

  @Test
  void authorizeAcceptsEveryTargetAndStoresReturnToInState() throws Exception {
    Bot bot = Bot.create(BotId.of("b_1"), USER, "Bot", "p", NOW);
    when(botRepository.findById(BotId.of("b_1"))).thenReturn(Optional.of(bot));
    when(googleOAuthClient.buildAuthorizationUrl(any(), any(), any()))
        .thenAnswer(inv -> "https://accounts.google.test/auth?state=" + inv.getArgument(0));

    for (String type : List.of("GOOGLE", "GOOGLE_CALENDAR", "GMAIL")) {
      for (String returnTo : List.of("ASSISTANT", "SETTINGS")) {
        String location = mvc.perform(get("/api/google/authorize")
                .param("botId", "b_1").param("type", type).param("returnTo", returnTo))
            .andExpect(status().isFound())
            .andReturn().getResponse().getHeader("Location");
        String state = location.substring(location.indexOf("state=") + 6);
        String json = new String(Base64.getUrlDecoder().decode(state), StandardCharsets.UTF_8);
        org.assertj.core.api.Assertions.assertThat(json)
            .contains("\"returnTo\":\"" + returnTo + "\"").contains("\"userId\":\"u_alice\"");
      }
    }
  }

  @Test
  void authorizeDefaultsToSettingsWhenReturnToIsMissing() throws Exception {
    Bot bot = Bot.create(BotId.of("b_1"), USER, "Bot", "p", NOW);
    when(botRepository.findById(BotId.of("b_1"))).thenReturn(Optional.of(bot));
    when(googleOAuthClient.buildAuthorizationUrl(any(), any(), any()))
        .thenAnswer(inv -> "https://accounts.google.test/auth?state=" + inv.getArgument(0));

    String location = mvc.perform(get("/api/google/authorize").param("botId", "b_1"))
        .andExpect(status().isFound()).andReturn().getResponse().getHeader("Location");
    String json = new String(Base64.getUrlDecoder().decode(
        location.substring(location.indexOf("state=") + 6)), StandardCharsets.UTF_8);
    org.assertj.core.api.Assertions.assertThat(json).contains("\"returnTo\":\"SETTINGS\"");
  }

  @Test
  void authorizeRejectsAnUnknownReturnToAndAnUnknownTarget() throws Exception {
    mvc.perform(get("/api/google/authorize")
            .param("botId", "b_1").param("returnTo", "https://evil.test"))
        .andExpect(status().isBadRequest());
    mvc.perform(get("/api/google/authorize")
            .param("botId", "b_1").param("type", "SMTP"))
        .andExpect(status().isBadRequest());
    verify(googleOAuthClient, never()).buildAuthorizationUrl(any(), any(), any());
  }

  @Test
  void authorizeReturns403WhenBotNotOwned() throws Exception {
    Bot bot = Bot.create(BotId.of("b_1"), UserId.of("u_other"), "Bot", "p", NOW);
    when(botRepository.findById(BotId.of("b_1"))).thenReturn(Optional.of(bot));

    mvc.perform(get("/api/google/authorize")
            .param("botId", "b_1")
            .param("type", "GMAIL"))
        .andExpect(status().isForbidden());
  }

  @Test
  void callbackConnectsBothWhenBothAreGrantedAndReturnsToTheAssistantPage() throws Exception {
    String state = encodeState(Map.of(
        "botId", "b_1", "type", "GOOGLE", "userId", "u_alice", "returnTo", "ASSISTANT"));
    Bot bot = Bot.create(BotId.of("b_1"), USER, "Bot", "p", NOW);
    when(botRepository.findById(BotId.of("b_1"))).thenReturn(Optional.of(bot));
    when(googleOAuthClient.exchangeCode(
        org.mockito.ArgumentMatchers.eq("auth-code"),
        org.mockito.ArgumentMatchers.eq("https://app.test/api/google/callback")))
        .thenReturn(OAuthTokens.of("acc-1", "ref-1", NOW.plusSeconds(3600),
            Set.of(CALENDAR, GMAIL)));
    when(idGenerator.newId()).thenReturn("i_new");
    when(integrationRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

    mvc.perform(get("/api/google/callback")
            .param("code", "auth-code")
            .param("state", state))
        .andExpect(status().is3xxRedirection())
        .andExpect(header().string("Location",
            "https://app.test/dashboard/bots/b_1?google=connected"));

    org.mockito.ArgumentCaptor<Integration> saved =
        org.mockito.ArgumentCaptor.forClass(Integration.class);
    verify(integrationRepository, org.mockito.Mockito.times(2)).save(saved.capture());
    org.assertj.core.api.Assertions.assertThat(saved.getAllValues())
        .extracting(Integration::type)
        .containsExactlyInAnyOrder(IntegrationType.GOOGLE_CALENDAR, IntegrationType.GMAIL);
    org.assertj.core.api.Assertions.assertThat(saved.getAllValues())
        .allSatisfy(i -> org.assertj.core.api.Assertions.assertThat(i.tokens())
            .get().extracting(OAuthTokens::refreshToken).isEqualTo("ref-1"));
    verify(announceChannel).announce(bot,
        Set.of(Connection.GOOGLE_CALENDAR, Connection.GMAIL));
  }

  @Test
  void callbackConnectsOnlyCalendarWhenGmailWasUnticked() throws Exception {
    String state = encodeState(Map.of(
        "botId", "b_1", "type", "GOOGLE", "userId", "u_alice", "returnTo", "SETTINGS"));
    Bot bot = Bot.create(BotId.of("b_1"), USER, "Bot", "p", NOW);
    when(botRepository.findById(BotId.of("b_1"))).thenReturn(Optional.of(bot));
    when(googleOAuthClient.exchangeCode(any(), any()))
        .thenReturn(OAuthTokens.of("acc-1", "ref-1", NOW.plusSeconds(3600), Set.of(CALENDAR)));
    when(idGenerator.newId()).thenReturn("i_new");
    when(integrationRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

    mvc.perform(get("/api/google/callback").param("code", "c").param("state", state))
        .andExpect(header().string("Location",
            "https://app.test/dashboard/bots/b_1/settings?google=partial"));

    org.mockito.ArgumentCaptor<Integration> saved =
        org.mockito.ArgumentCaptor.forClass(Integration.class);
    verify(integrationRepository).save(saved.capture());
    org.assertj.core.api.Assertions.assertThat(saved.getValue().type())
        .isEqualTo(IntegrationType.GOOGLE_CALENDAR);
    verify(announceChannel).announce(bot, Set.of(Connection.GOOGLE_CALENDAR));
  }

  @Test
  void callbackLeavesAnExistingMailboxAloneAndConnectsCalendarOnly() throws Exception {
    String state = encodeState(Map.of(
        "botId", "b_1", "type", "GOOGLE", "userId", "u_alice", "returnTo", "ASSISTANT"));
    Bot bot = Bot.create(BotId.of("b_1"), USER, "Bot", "p", NOW);
    Integration smtp = Integration.placeholder(
        IntegrationId.of("i_smtp"), BotId.of("b_1"), IntegrationType.SMTP);
    smtp.connectSmtp(new Integration.SmtpCredentials("smtp.test", 587, "u", "p",
        com.expressai.domain.valuetype.Email.of("shop@example.com"),
        Integration.SmtpSecurity.STARTTLS));
    when(botRepository.findById(BotId.of("b_1"))).thenReturn(Optional.of(bot));
    when(integrationRepository.findByBotIdAndType(BotId.of("b_1"), IntegrationType.SMTP))
        .thenReturn(Optional.of(smtp));
    when(googleOAuthClient.exchangeCode(any(), any()))
        .thenReturn(OAuthTokens.of("acc-1", "ref-1", NOW.plusSeconds(3600),
            Set.of(CALENDAR, GMAIL)));
    when(idGenerator.newId()).thenReturn("i_new");
    when(integrationRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

    mvc.perform(get("/api/google/callback").param("code", "c").param("state", state))
        .andExpect(header().string("Location",
            "https://app.test/dashboard/bots/b_1?google=connected"));

    org.mockito.ArgumentCaptor<Integration> saved =
        org.mockito.ArgumentCaptor.forClass(Integration.class);
    verify(integrationRepository).save(saved.capture());
    org.assertj.core.api.Assertions.assertThat(saved.getValue().type())
        .isEqualTo(IntegrationType.GOOGLE_CALENDAR);
    verify(announceChannel).announce(bot, Set.of(Connection.GOOGLE_CALENDAR));
  }

  @Test
  void aConsentForTheMissingCalendarDoesNotRepointAWorkingGmail() throws Exception {
    // Gmail already sends as business@...; the owner connects Calendar from the assistant page
    // and may pick another Google account on Google's screen: Gmail must stay as it was.
    String state = encodeState(Map.of(
        "botId", "b_1", "type", "GOOGLE", "userId", "u_alice", "returnTo", "ASSISTANT"));
    Bot bot = Bot.create(BotId.of("b_1"), USER, "Bot", "p", NOW);
    Integration gmail = Integration.placeholder(
        IntegrationId.of("i_gmail"), BotId.of("b_1"), IntegrationType.GMAIL);
    gmail.connect(OAuthTokens.of("old-acc", "old-ref", NOW.plusSeconds(3600)));
    when(botRepository.findById(BotId.of("b_1"))).thenReturn(Optional.of(bot));
    when(integrationRepository.findByBotIdAndType(BotId.of("b_1"), IntegrationType.GMAIL))
        .thenReturn(Optional.of(gmail));
    when(googleOAuthClient.exchangeCode(any(), any()))
        .thenReturn(OAuthTokens.of("acc-1", "ref-1", NOW.plusSeconds(3600),
            Set.of(CALENDAR, GMAIL)));
    when(idGenerator.newId()).thenReturn("i_new");
    when(integrationRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

    mvc.perform(get("/api/google/callback").param("code", "c").param("state", state))
        .andExpect(header().string("Location",
            "https://app.test/dashboard/bots/b_1?google=connected"));

    org.mockito.ArgumentCaptor<Integration> saved =
        org.mockito.ArgumentCaptor.forClass(Integration.class);
    verify(integrationRepository).save(saved.capture());
    org.assertj.core.api.Assertions.assertThat(saved.getValue().type())
        .isEqualTo(IntegrationType.GOOGLE_CALENDAR);
    org.assertj.core.api.Assertions.assertThat(gmail.tokens().get().refreshToken())
        .isEqualTo("old-ref");
    verify(announceChannel).announce(bot, Set.of(Connection.GOOGLE_CALENDAR));
  }

  @Test
  void theGmailButtonReconnectsGmailButLeavesAWorkingCalendarAlone() throws Exception {
    String state = encodeState(Map.of(
        "botId", "b_1", "type", "GMAIL", "userId", "u_alice", "returnTo", "SETTINGS"));
    Bot bot = Bot.create(BotId.of("b_1"), USER, "Bot", "p", NOW);
    Integration cal = Integration.placeholder(
        IntegrationId.of("i_cal"), BotId.of("b_1"), IntegrationType.GOOGLE_CALENDAR);
    cal.connect(OAuthTokens.of("old-acc", "old-ref", NOW.plusSeconds(3600)));
    cal.chooseCalendar("shop@group.calendar.google.com", "Shop");
    Integration gmail = Integration.placeholder(
        IntegrationId.of("i_gmail"), BotId.of("b_1"), IntegrationType.GMAIL);
    gmail.connect(OAuthTokens.of("old-acc", "old-ref", NOW.plusSeconds(3600)));
    when(botRepository.findById(BotId.of("b_1"))).thenReturn(Optional.of(bot));
    when(integrationRepository.findByBotIdAndType(BotId.of("b_1"), IntegrationType.GOOGLE_CALENDAR))
        .thenReturn(Optional.of(cal));
    when(integrationRepository.findByBotIdAndType(BotId.of("b_1"), IntegrationType.GMAIL))
        .thenReturn(Optional.of(gmail));
    when(googleOAuthClient.exchangeCode(any(), any()))
        .thenReturn(OAuthTokens.of("acc-2", "ref-2", NOW.plusSeconds(3600),
            Set.of(CALENDAR, GMAIL)));
    when(integrationRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

    mvc.perform(get("/api/google/callback").param("code", "c").param("state", state))
        .andExpect(status().is3xxRedirection());

    org.mockito.ArgumentCaptor<Integration> saved =
        org.mockito.ArgumentCaptor.forClass(Integration.class);
    verify(integrationRepository).save(saved.capture());
    org.assertj.core.api.Assertions.assertThat(saved.getValue().type())
        .isEqualTo(IntegrationType.GMAIL);
    org.assertj.core.api.Assertions.assertThat(saved.getValue().tokens().get().refreshToken())
        .isEqualTo("ref-2");
    org.assertj.core.api.Assertions.assertThat(cal.tokens().get().refreshToken())
        .isEqualTo("old-ref");
    org.assertj.core.api.Assertions.assertThat(cal.calendarId())
        .contains("shop@group.calendar.google.com");
  }

  @Test
  void reconnectingCalendarDropsAChosenCalendarTheNewAccountCannotWriteTo() throws Exception {
    String state = encodeState(Map.of(
        "botId", "b_1", "type", "GOOGLE_CALENDAR", "userId", "u_alice", "returnTo", "SETTINGS"));
    Bot bot = Bot.create(BotId.of("b_1"), USER, "Bot", "p", NOW);
    Integration cal = Integration.placeholder(
        IntegrationId.of("i_cal"), BotId.of("b_1"), IntegrationType.GOOGLE_CALENDAR);
    cal.connect(OAuthTokens.of("old-acc", "old-ref", NOW.plusSeconds(3600)));
    cal.chooseCalendar("shop@group.calendar.google.com", "Shop");
    when(botRepository.findById(BotId.of("b_1"))).thenReturn(Optional.of(bot));
    when(integrationRepository.findByBotIdAndType(BotId.of("b_1"), IntegrationType.GOOGLE_CALENDAR))
        .thenReturn(Optional.of(cal));
    when(googleOAuthClient.exchangeCode(any(), any()))
        .thenReturn(OAuthTokens.of("acc-2", "ref-2", NOW.plusSeconds(3600), Set.of(CALENDAR)));
    when(calendarGateway.listCalendars("acc-2")).thenReturn(List.of(
        new com.expressai.application.port.out.CalendarGateway.CalendarSummary(
            "other@gmail.com", "Other", true, true)));
    when(integrationRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

    mvc.perform(get("/api/google/callback").param("code", "c").param("state", state))
        .andExpect(status().is3xxRedirection());

    org.assertj.core.api.Assertions.assertThat(cal.calendarId()).isEmpty();
    org.assertj.core.api.Assertions.assertThat(cal.tokens().get().refreshToken()).isEqualTo("ref-2");
  }

  @Test
  void reconnectingCalendarKeepsAChosenCalendarTheAccountCanStillWriteTo() throws Exception {
    String state = encodeState(Map.of(
        "botId", "b_1", "type", "GOOGLE_CALENDAR", "userId", "u_alice", "returnTo", "SETTINGS"));
    Bot bot = Bot.create(BotId.of("b_1"), USER, "Bot", "p", NOW);
    Integration cal = Integration.placeholder(
        IntegrationId.of("i_cal"), BotId.of("b_1"), IntegrationType.GOOGLE_CALENDAR);
    cal.connect(OAuthTokens.of("old-acc", "old-ref", NOW.plusSeconds(3600)));
    cal.chooseCalendar("shop@group.calendar.google.com", "Shop");
    when(botRepository.findById(BotId.of("b_1"))).thenReturn(Optional.of(bot));
    when(integrationRepository.findByBotIdAndType(BotId.of("b_1"), IntegrationType.GOOGLE_CALENDAR))
        .thenReturn(Optional.of(cal));
    when(googleOAuthClient.exchangeCode(any(), any()))
        .thenReturn(OAuthTokens.of("acc-1b", "ref-1b", NOW.plusSeconds(3600), Set.of(CALENDAR)));
    when(calendarGateway.listCalendars("acc-1b")).thenReturn(List.of(
        new com.expressai.application.port.out.CalendarGateway.CalendarSummary(
            "shop@group.calendar.google.com", "Shop", false, true)));
    when(integrationRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

    mvc.perform(get("/api/google/callback").param("code", "c").param("state", state))
        .andExpect(status().is3xxRedirection());

    org.assertj.core.api.Assertions.assertThat(cal.calendarId())
        .contains("shop@group.calendar.google.com");
  }

  @Test
  void callbackUpdatesExistingIntegrationInPlace() throws Exception {
    String state = encodeState(Map.of(
        "botId", "b_1", "type", "GOOGLE_CALENDAR", "userId", "u_alice"));
    Bot bot = Bot.create(BotId.of("b_1"), USER, "Bot", "p", NOW);
    Integration existing = Integration.placeholder(
        IntegrationId.of("i_existing"), BotId.of("b_1"), IntegrationType.GOOGLE_CALENDAR);
    when(botRepository.findById(BotId.of("b_1"))).thenReturn(Optional.of(bot));
    when(googleOAuthClient.exchangeCode(any(), any()))
        .thenReturn(OAuthTokens.of("acc-2", "ref-2", NOW.plusSeconds(3600),
            Set.of(CALENDAR)));
    when(integrationRepository.findByBotIdAndType(BotId.of("b_1"), IntegrationType.GOOGLE_CALENDAR))
        .thenReturn(Optional.of(existing));
    when(integrationRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

    mvc.perform(get("/api/google/callback")
            .param("code", "auth-code")
            .param("state", state))
        .andExpect(status().is3xxRedirection());

    verify(integrationRepository).save(existing);
    verify(idGenerator, never()).newId();
  }

  @Test
  void callbackBouncesToDashboardWhenStateUserIdDoesNotMatchSession() throws Exception {
    String state = encodeState(Map.of(
        "botId", "b_1", "type", "GMAIL", "userId", "u_other"));

    mvc.perform(get("/api/google/callback")
            .param("code", "auth-code")
            .param("state", state))
        .andExpect(status().is3xxRedirection())
        .andExpect(header().string("Location", "https://app.test/dashboard"));

    verify(googleOAuthClient, never()).exchangeCode(any(), any());
    verify(integrationRepository, never()).save(any());
    verify(announceChannel, never()).announce(any(), org.mockito.ArgumentMatchers.<Set<Connection>>any());
  }

  @Test
  void callbackReturnsACancelToThePageTheOwnerStartedFrom() throws Exception {
    String state = encodeState(Map.of(
        "botId", "b_1", "type", "GOOGLE", "userId", "u_alice", "returnTo", "ASSISTANT"));
    Bot bot = Bot.create(BotId.of("b_1"), USER, "Bot", "p", NOW);
    when(botRepository.findById(BotId.of("b_1"))).thenReturn(Optional.of(bot));

    mvc.perform(get("/api/google/callback")
            .param("error", "access_denied").param("state", state))
        .andExpect(header().string("Location",
            "https://app.test/dashboard/bots/b_1?google=cancelled"));

    verify(googleOAuthClient, never()).exchangeCode(any(), any());
    verify(integrationRepository, never()).save(any());
    verify(announceChannel, never()).announce(any(), org.mockito.ArgumentMatchers.<Set<Connection>>any());
  }

  @Test
  void callbackBouncesToDashboardWhenGoogleReturnsError() throws Exception {
    mvc.perform(get("/api/google/callback")
            .param("error", "access_denied"))
        .andExpect(status().is3xxRedirection())
        .andExpect(header().string("Location", "https://app.test/dashboard"));
  }

  private static String encodeState(Map<String, String> claims) throws Exception {
    String json = new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(claims);
    return Base64.getUrlEncoder().withoutPadding()
        .encodeToString(json.getBytes(StandardCharsets.UTF_8));
  }
}
