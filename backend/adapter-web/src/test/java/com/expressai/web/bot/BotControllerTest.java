package com.expressai.web.bot;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.expressai.application.port.in.ConfigureDailyReminderUseCase;
import com.expressai.application.port.in.ConfigureOrderCutoffUseCase;
import com.expressai.application.port.in.CreateBotUseCase;
import com.expressai.application.port.in.DeleteBotUseCase;
import com.expressai.application.port.in.RefreshWebsiteKnowledgeUseCase;
import com.expressai.application.port.in.UpdateBotSettingsUseCase;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.application.port.out.IntegrationRepository;
import com.expressai.application.port.out.WhatsappTemplateGateway;
import com.expressai.application.service.DetectEmailRepliesService;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Integration;
import com.expressai.domain.enums.IntegrationType;
import com.expressai.domain.enums.ReplyMode;
import com.expressai.domain.exception.BotOwnershipException;
import com.expressai.domain.exception.CapabilityNotProvisionedException;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.IntegrationId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.Email;
import com.expressai.web.error.RestExceptionHandler;
import com.expressai.web.security.AuthenticatedUser;
import com.expressai.web.security.CurrentUserArgumentResolver;
import com.expressai.web.security.WebMvcConfig;
import com.expressai.web.security.WebSecurityConfig;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = BotController.class)
@Import({WebSecurityConfig.class, RestExceptionHandler.class, WebMvcConfig.class,
    CurrentUserArgumentResolver.class})
class BotControllerTest {

  private static final UserId USER = UserId.of("u_alice");
  private static final Instant NOW = Instant.parse("2026-04-30T10:00:00Z");

  @Autowired MockMvc mvc;

  @MockitoBean CreateBotUseCase createBotUseCase;
  @MockitoBean UpdateBotSettingsUseCase updateBotUseCase;
  @MockitoBean DeleteBotUseCase deleteBotUseCase;
  @MockitoBean ConfigureDailyReminderUseCase configureDailyReminderUseCase;
  @MockitoBean ConfigureOrderCutoffUseCase configureOrderCutoffUseCase;
  @MockitoBean com.expressai.application.port.in.ConfigureBatchPreorderUseCase configureBatchPreorderUseCase;
  @MockitoBean com.expressai.application.port.in.ConfigureOperatingHoursUseCase configureOperatingHoursUseCase;
  @MockitoBean com.expressai.application.port.in.ConfigureReferralCampaignUseCase configureReferralCampaignUseCase;
  @MockitoBean com.expressai.application.port.in.ConfigureVoiceCallsUseCase configureVoiceCallsUseCase;
  @MockitoBean com.expressai.application.port.in.GetBatchPreorderStatusUseCase batchPreorderStatusUseCase;
  @MockitoBean com.expressai.application.port.in.DecideDailyBatchUseCase decideDailyBatchUseCase;
  @MockitoBean com.expressai.application.port.in.ManageDailyManualOrdersUseCase manualOrdersUseCase;
  @MockitoBean com.expressai.application.port.in.SendContactBroadcastUseCase contactBroadcastUseCase;
  @MockitoBean com.expressai.application.port.in.SyncBotAvatarUseCase syncBotAvatarUseCase;
  @MockitoBean com.expressai.application.port.in.GetBotMetricsUseCase getBotMetricsUseCase;
  @MockitoBean RefreshWebsiteKnowledgeUseCase refreshWebsiteKnowledgeUseCase;
  @MockitoBean com.expressai.application.port.in.ChooseCalendarUseCase chooseCalendarUseCase;
  @MockitoBean com.expressai.application.port.in.ProvisionVoicemailUseCase provisionVoicemailUseCase;
  @MockitoBean BotRepository botRepository;
  @MockitoBean ConversationRepository conversationRepository;
  @MockitoBean IntegrationRepository integrationRepository;
  @MockitoBean com.expressai.application.port.out.SmtpMailGateway smtpMailGateway;
  @MockitoBean com.expressai.application.port.out.MailReaderGateway mailReaderGateway;
  @MockitoBean com.expressai.application.port.out.WhatsappTemplateGateway whatsappTemplateGateway;
  @MockitoBean com.expressai.application.port.out.IdGenerator idGenerator;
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
  void theUnreadOwnerPostsRideOnTheBotListAndClearOnceRead() throws Exception {
    Bot bot = Bot.create(BotId.of("b_1"), USER, "Concierge", "Friendly", NOW);
    when(botRepository.findByOwner(USER)).thenReturn(List.of(bot));
    when(conversationRepository.countOwnerUnread(List.of(BotId.of("b_1"))))
        .thenReturn(java.util.Map.of(BotId.of("b_1"), 2))
        .thenReturn(java.util.Map.of());

    mvc.perform(get("/api/bots")).andExpect(jsonPath("$[0].ownerUnread").value(2));
    mvc.perform(get("/api/bots")).andExpect(jsonPath("$[0].ownerUnread").value(0));
  }

  @Test
  void ownerThreadStartedRidesOnTheListAndOnTheSingleBot() throws Exception {
    Bot bot = Bot.create(BotId.of("b_1"), USER, "Concierge", "Friendly", NOW);
    when(botRepository.findByOwner(USER)).thenReturn(List.of(bot));
    when(botRepository.findById(BotId.of("b_1"))).thenReturn(java.util.Optional.of(bot));
    when(conversationRepository.findBotsWithStartedOwnerThread(List.of(BotId.of("b_1"))))
        .thenReturn(java.util.Set.of())
        .thenReturn(java.util.Set.of(BotId.of("b_1")))
        .thenReturn(java.util.Set.of());

    mvc.perform(get("/api/bots")).andExpect(jsonPath("$[0].ownerThreadStarted").value(false));
    mvc.perform(get("/api/bots/b_1")).andExpect(jsonPath("$.ownerThreadStarted").value(true));
    mvc.perform(get("/api/bots/b_1")).andExpect(jsonPath("$.ownerThreadStarted").value(false));
  }

  @Test
  void listBotsReturnsOwnerBots() throws Exception {
    Bot bot = Bot.create(BotId.of("b_1"), USER, "Concierge", "Friendly", NOW);
    bot.attachWhatsappPhoneNumber("PNID_1", "+15551234567", NOW);
    when(botRepository.findByOwner(USER)).thenReturn(List.of(bot));

    mvc.perform(get("/api/bots"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].id").value("b_1"))
        .andExpect(jsonPath("$[0].name").value("Concierge"))
        .andExpect(jsonPath("$[0].whatsappPhoneNumberId").value("PNID_1"))
        .andExpect(jsonPath("$[0].status").value("CONNECTED"));
  }

  @Test
  void createBotCreatesDraftBot() throws Exception {
    Bot draft = Bot.create(BotId.of("b_new"), USER, "Concierge", "Friendly", NOW);
    when(createBotUseCase.createDraft(any())).thenReturn(draft);

    mvc.perform(post("/api/bots").with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"name\":\"Concierge\",\"personality\":\"Friendly\"}"))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.id").value("b_new"))
        .andExpect(jsonPath("$.status").value("CREATED"))
        .andExpect(jsonPath("$.coexistence").value(false));
  }

  @Test
  void createBotForwardsThePetAndReturnsIt() throws Exception {
    Bot draft = Bot.create(BotId.of("b_new"), USER, "Luna", "Hair salon", NOW);
    draft.choosePet(com.expressai.domain.valuetype.PetLook.plain(
        com.expressai.domain.enums.AssistantPetColor.SKY), "data:image/jpeg;base64,PET", NOW);
    org.mockito.ArgumentCaptor<CreateBotUseCase.DraftCommand> captor =
        org.mockito.ArgumentCaptor.forClass(CreateBotUseCase.DraftCommand.class);
    when(createBotUseCase.createDraft(captor.capture())).thenReturn(draft);

    mvc.perform(post("/api/bots").with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"name\":\"Luna\",\"personality\":\"Hair salon\","
                + "\"avatarMascot\":\"sky\",\"avatarUrl\":\"data:image/jpeg;base64,PET\"}"))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.avatarMascot").value("sky"));

    org.assertj.core.api.Assertions.assertThat(captor.getValue().avatarPet())
        .isEqualTo(com.expressai.domain.valuetype.PetLook.plain(
            com.expressai.domain.enums.AssistantPetColor.SKY));
  }

  private static final com.expressai.domain.valuetype.PetLook FULL_LOOK =
      new com.expressai.domain.valuetype.PetLook(
          com.expressai.domain.enums.AssistantPetColor.SKY,
          com.expressai.domain.enums.AssistantPetHair.LONG,
          com.expressai.domain.enums.AssistantPetHairColor.BLOND,
          com.expressai.domain.enums.AssistantPetGlasses.ROUND);

  private static final String FULL_LOOK_JSON =
      "\"avatarMascot\":\"sky\",\"avatarHair\":\"long\",\"avatarHairColor\":\"blond\","
          + "\"avatarGlasses\":\"round\",\"avatarUrl\":\"data:image/jpeg;base64,PET\"";

  @Test
  void createBotForwardsAFullLookAndEchoesAllFourFields() throws Exception {
    Bot draft = Bot.create(BotId.of("b_new"), USER, "Luna", "Hair salon", NOW);
    draft.choosePet(FULL_LOOK, "data:image/jpeg;base64,PET", NOW);
    org.mockito.ArgumentCaptor<CreateBotUseCase.DraftCommand> captor =
        org.mockito.ArgumentCaptor.forClass(CreateBotUseCase.DraftCommand.class);
    when(createBotUseCase.createDraft(captor.capture())).thenReturn(draft);

    mvc.perform(post("/api/bots").with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"name\":\"Luna\",\"personality\":\"Hair salon\"," + FULL_LOOK_JSON + "}"))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.avatarMascot").value("sky"))
        .andExpect(jsonPath("$.avatarHair").value("long"))
        .andExpect(jsonPath("$.avatarHairColor").value("blond"))
        .andExpect(jsonPath("$.avatarGlasses").value("round"));

    org.assertj.core.api.Assertions.assertThat(captor.getValue().avatarPet())
        .isEqualTo(FULL_LOOK);
  }

  @Test
  void createBotRejectsABadLook() throws Exception {
    String[] badFields = {
        // accessories without a pet colour
        "\"avatarHair\":\"long\",\"avatarHairColor\":\"blond\"",
        "\"avatarGlasses\":\"round\"",
        // unknown ids
        "\"avatarMascot\":\"sky\",\"avatarHair\":\"mohawk\",\"avatarHairColor\":\"blond\"",
        "\"avatarMascot\":\"sky\",\"avatarHair\":\"long\",\"avatarHairColor\":\"green\"",
        "\"avatarMascot\":\"sky\",\"avatarGlasses\":\"aviator\"",
        // hair without a hair colour, and the reverse
        "\"avatarMascot\":\"sky\",\"avatarHair\":\"curly\"",
        "\"avatarMascot\":\"sky\",\"avatarHairColor\":\"blond\""
    };
    for (String fields : badFields) {
      mvc.perform(post("/api/bots").with(csrf())
              .contentType(MediaType.APPLICATION_JSON)
              .content("{\"name\":\"Luna\",\"personality\":\"x\"," + fields
                  + ",\"avatarUrl\":\"data:image/jpeg;base64,PET\"}"))
          .andExpect(status().isBadRequest());
    }

    verifyNoInteractions(createBotUseCase);
  }

  @Test
  void createBotRejectsAnUnknownPetColour() throws Exception {
    mvc.perform(post("/api/bots").with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"name\":\"Luna\",\"personality\":\"x\",\"avatarMascot\":\"magenta\","
                + "\"avatarUrl\":\"data:image/jpeg;base64,PET\"}"))
        .andExpect(status().isBadRequest());

    verifyNoInteractions(createBotUseCase);
  }

  @Test
  void updateBotForwardsThePetWithItsRender() throws Exception {
    Bot bot = Bot.create(BotId.of("b_1"), USER, "Luna", "Friendly", NOW);
    bot.choosePet(com.expressai.domain.valuetype.PetLook.plain(
        com.expressai.domain.enums.AssistantPetColor.CORAL), "data:image/jpeg;base64,PET", NOW);
    org.mockito.ArgumentCaptor<UpdateBotSettingsUseCase.Command> captor =
        org.mockito.ArgumentCaptor.forClass(UpdateBotSettingsUseCase.Command.class);
    when(updateBotUseCase.update(captor.capture())).thenReturn(bot);

    mvc.perform(put("/api/bots/b_1").with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"avatarMascot\":\"coral\",\"avatarUrl\":\"data:image/jpeg;base64,PET\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.avatarMascot").value("coral"));

    org.assertj.core.api.Assertions.assertThat(captor.getValue().avatarPet())
        .isEqualTo(com.expressai.application.port.in.Patch.set(
            com.expressai.domain.valuetype.PetLook.plain(
                com.expressai.domain.enums.AssistantPetColor.CORAL)));
  }

  @Test
  void updateBotForwardsAFullLookAndEchoesAllFourFields() throws Exception {
    Bot bot = Bot.create(BotId.of("b_1"), USER, "Luna", "Friendly", NOW);
    bot.choosePet(FULL_LOOK, "data:image/jpeg;base64,PET", NOW);
    org.mockito.ArgumentCaptor<UpdateBotSettingsUseCase.Command> captor =
        org.mockito.ArgumentCaptor.forClass(UpdateBotSettingsUseCase.Command.class);
    when(updateBotUseCase.update(captor.capture())).thenReturn(bot);

    mvc.perform(put("/api/bots/b_1").with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content("{" + FULL_LOOK_JSON + "}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.avatarMascot").value("sky"))
        .andExpect(jsonPath("$.avatarHair").value("long"))
        .andExpect(jsonPath("$.avatarHairColor").value("blond"))
        .andExpect(jsonPath("$.avatarGlasses").value("round"));

    org.assertj.core.api.Assertions.assertThat(captor.getValue().avatarPet())
        .isEqualTo(com.expressai.application.port.in.Patch.set(FULL_LOOK));
  }

  @Test
  void updateBotRejectsABadLook() throws Exception {
    String[] badFields = {
        "\"avatarHair\":\"long\",\"avatarHairColor\":\"blond\"",
        "\"avatarGlasses\":\"round\"",
        "\"avatarMascot\":\"sky\",\"avatarHair\":\"mohawk\",\"avatarHairColor\":\"blond\"",
        "\"avatarMascot\":\"sky\",\"avatarHair\":\"long\",\"avatarHairColor\":\"green\"",
        "\"avatarMascot\":\"sky\",\"avatarGlasses\":\"aviator\"",
        "\"avatarMascot\":\"sky\",\"avatarHair\":\"curly\"",
        "\"avatarMascot\":\"sky\",\"avatarHairColor\":\"blond\""
    };
    for (String fields : badFields) {
      mvc.perform(put("/api/bots/b_1").with(csrf())
              .contentType(MediaType.APPLICATION_JSON)
              .content("{" + fields + ",\"avatarUrl\":\"data:image/jpeg;base64,PET\"}"))
          .andExpect(status().isBadRequest());
    }

    verify(updateBotUseCase, never()).update(any());
  }

  @Test
  void updateBotRejectsAnUnknownPetColour() throws Exception {
    mvc.perform(put("/api/bots/b_1").with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"avatarMascot\":\"magenta\",\"avatarUrl\":\"data:image/jpeg;base64,PET\"}"))
        .andExpect(status().isBadRequest());

    verify(updateBotUseCase, never()).update(any());
  }

  @Test
  void updateBotMapsAPetWithoutItsRenderTo400() throws Exception {
    when(updateBotUseCase.update(any())).thenThrow(
        new IllegalArgumentException("a pet avatar needs its JPEG render (data:image/jpeg)"));

    mvc.perform(put("/api/bots/b_1").with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"avatarMascot\":\"coral\"}"))
        .andExpect(status().isBadRequest());
  }

  @Test
  void createBotRejectsBlankName() throws Exception {
    mvc.perform(post("/api/bots").with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"name\":\"\",\"personality\":\"x\"}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error").value("validation_error"));
  }

  @Test
  void getBotReturnsBotWhenOwned() throws Exception {
    Bot bot = Bot.create(BotId.of("b_1"), USER, "Concierge", "Friendly", NOW);
    when(botRepository.findById(BotId.of("b_1"))).thenReturn(Optional.of(bot));

    mvc.perform(get("/api/bots/b_1"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.id").value("b_1"));
  }

  // ── Google tools on the single bot (assistant-connects-google) ────────────────────────────

  private Integration connected(IntegrationType type) {
    Integration i = Integration.placeholder(IntegrationId.of("i_" + type), BotId.of("b_1"), type);
    i.connect(Integration.OAuthTokens.of("acc", "ref", NOW.plusSeconds(3600)));
    return i;
  }

  private Integration mailbox(boolean imap) {
    Integration i = Integration.placeholder(
        IntegrationId.of("i_smtp"), BotId.of("b_1"), IntegrationType.SMTP);
    i.connectSmtp(new Integration.SmtpCredentials("smtp.test", 587, "u", "p",
        com.expressai.domain.valuetype.Email.of("shop@example.com"),
        Integration.SmtpSecurity.STARTTLS));
    if (imap) {
      i.enableImap(new Integration.ImapEndpoint(
          "imap.test", 993, Integration.SmtpSecurity.SSL));
    }
    return i;
  }

  private void getBotWith(Integration... rows) {
    Bot bot = Bot.create(BotId.of("b_1"), USER, "Concierge", "Friendly", NOW);
    when(botRepository.findById(BotId.of("b_1"))).thenReturn(Optional.of(bot));
    when(integrationRepository.findByBotId(BotId.of("b_1"))).thenReturn(List.of(rows));
  }

  @Test
  void getBotReportsNoGoogleToolsAndNoEmailSenderWhenNothingIsConnected() throws Exception {
    getBotWith();

    mvc.perform(get("/api/bots/b_1"))
        .andExpect(jsonPath("$.googleCalendarConnected").value(false))
        .andExpect(jsonPath("$.gmailConnected").value(false))
        .andExpect(jsonPath("$.emailSender").doesNotExist())
        .andExpect(jsonPath("$.emailSenderAddress").doesNotExist());
  }

  @Test
  void getBotReportsCalendarOnly() throws Exception {
    getBotWith(connected(IntegrationType.GOOGLE_CALENDAR));

    mvc.perform(get("/api/bots/b_1"))
        .andExpect(jsonPath("$.googleCalendarConnected").value(true))
        .andExpect(jsonPath("$.gmailConnected").value(false))
        .andExpect(jsonPath("$.emailSender").doesNotExist());
  }

  @Test
  void getBotReportsGmailAsTheEmailSender() throws Exception {
    getBotWith(connected(IntegrationType.GOOGLE_CALENDAR), connected(IntegrationType.GMAIL));

    mvc.perform(get("/api/bots/b_1"))
        .andExpect(jsonPath("$.googleCalendarConnected").value(true))
        .andExpect(jsonPath("$.gmailConnected").value(true))
        .andExpect(jsonPath("$.emailSender").value("GMAIL"))
        .andExpect(jsonPath("$.emailSenderAddress").doesNotExist());
  }

  @Test
  void getBotNamesTheMailboxWhenAnEmailAccountSends() throws Exception {
    getBotWith(connected(IntegrationType.GOOGLE_CALENDAR), mailbox(true));

    mvc.perform(get("/api/bots/b_1"))
        .andExpect(jsonPath("$.gmailConnected").value(false))
        .andExpect(jsonPath("$.emailSender").value("MAILBOX"))
        .andExpect(jsonPath("$.emailSenderAddress").value("shop@example.com"));
  }

  @Test
  void anEmailAccountWithInboxReadingOutranksGmailAsTheSender() throws Exception {
    getBotWith(connected(IntegrationType.GMAIL), mailbox(true));

    mvc.perform(get("/api/bots/b_1"))
        .andExpect(jsonPath("$.gmailConnected").value(true))
        .andExpect(jsonPath("$.emailSender").value("MAILBOX"));
  }

  @Test
  void getBotReturns404WhenMissing() throws Exception {
    when(botRepository.findById(BotId.of("missing"))).thenReturn(Optional.empty());

    mvc.perform(get("/api/bots/missing"))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.error").value("not_found"));
  }

  @Test
  void getBotReturns403WhenNotOwner() throws Exception {
    Bot bot = Bot.create(BotId.of("b_1"), UserId.of("u_other"), "Concierge", "Friendly", NOW);
    when(botRepository.findById(BotId.of("b_1"))).thenReturn(Optional.of(bot));

    mvc.perform(get("/api/bots/b_1"))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.error").value("forbidden"));
  }

  @Test
  void updateBotForwardsPatchAndReturnsUpdatedBot() throws Exception {
    Bot bot = Bot.create(BotId.of("b_1"), USER, "Concierge", "Friendly", NOW);
    bot.changeReplyMode(ReplyMode.WHITELIST, NOW);
    when(updateBotUseCase.update(any())).thenReturn(bot);

    mvc.perform(put("/api/bots/b_1").with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"replyMode\":\"WHITELIST\",\"whitelistNumbers\":[\"+5511999999999\"]}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.replyMode").value("WHITELIST"));

    verify(updateBotUseCase).update(any());
  }

  @Test
  void updateBotByWhatsappPhoneNumberIdForwardsPatchAndReturnsUpdatedBot() throws Exception {
    Bot bot = Bot.create(BotId.of("b_1"), USER, "Concierge", "Friendly", NOW);
    bot.attachWhatsappPhoneNumber("1121621001032287", "+15551234567", NOW);
    when(botRepository.findByWhatsappPhoneNumberId("1121621001032287")).thenReturn(Optional.of(bot));
    when(updateBotUseCase.update(any())).thenReturn(bot);

    mvc.perform(put("/api/bots/whatsapp/1121621001032287").with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content("{" +
                "\"personality\":\"Casa Ejemplo assistant\"," +
                "\"notificationEmail\":\"pedidos@example.org\"" +
                "}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.id").value("b_1"));

    verify(botRepository).findByWhatsappPhoneNumberId("1121621001032287");
    verify(updateBotUseCase).update(any());
  }

  @Test
  void updateBotByWhatsappPhoneNumberIdReturns404WhenMissing() throws Exception {
    when(botRepository.findByWhatsappPhoneNumberId("missing")).thenReturn(Optional.empty());

    mvc.perform(put("/api/bots/whatsapp/missing").with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content("{}"))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.error").value("not_found"));
  }

  @Test
  void deleteBotDelegatesToUseCaseAndReturns204() throws Exception {
    mvc.perform(delete("/api/bots/b_1").with(csrf()))
        .andExpect(status().isNoContent());

    verify(deleteBotUseCase).delete(any());
  }

  @Test
  void deleteBotReturns403WhenUseCaseRejectsOwnership() throws Exception {
    org.mockito.Mockito.doThrow(
            new BotOwnershipException(BotId.of("b_1"), UserId.of("u_other"), USER))
        .when(deleteBotUseCase).delete(any());

    mvc.perform(delete("/api/bots/b_1").with(csrf()))
        .andExpect(status().isForbidden());
  }

  @Test
  void configureVoiceCallsReturnsUpdatedBot() throws Exception {
    Bot bot = Bot.create(BotId.of("b_1"), USER, "Concierge", "Friendly", NOW);
    bot.setCapabilities(List.of(Bot.CAPABILITY_VOICE_CALLS), NOW);
    bot.configureVoiceCalls(
        new com.expressai.domain.valuetype.VoiceCallSettings(
            true, "Ana", "+34600111222",
            java.util.Set.of(java.time.DayOfWeek.MONDAY),
            java.time.LocalTime.of(9, 0), java.time.LocalTime.of(18, 0)),
        NOW);
    when(configureVoiceCallsUseCase.configure(any())).thenReturn(bot);

    mvc.perform(put("/api/bots/b_1/voice-calls").with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"enabled\":true,\"greetingName\":\"Ana\",\"transferNumber\":\"+34600111222\","
                + "\"transferDays\":[\"MONDAY\"],\"transferFrom\":\"09:00\",\"transferTo\":\"18:00\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.voiceCalls.enabled").value(true))
        .andExpect(jsonPath("$.voiceCalls.greetingName").value("Ana"))
        .andExpect(jsonPath("$.voiceCalls.transferDays[0]").value("MONDAY"));

    verify(configureVoiceCallsUseCase).configure(any());
  }

  @Test
  void configureVoiceCallsExposesTheVoicemailRequestItQueued() throws Exception {
    Bot bot = Bot.create(BotId.of("b_1"), USER, "Concierge", "Friendly", NOW);
    bot.attachWhatsappPhoneNumber("PNID_1", "+15551234567", NOW);
    bot.setCapabilities(List.of(Bot.CAPABILITY_VOICE_CALLS), NOW);
    bot.configureVoiceCalls(
        new com.expressai.domain.valuetype.VoiceCallSettings(
            true, "Ana", null, java.util.Set.of(),
            java.time.LocalTime.of(9, 0), java.time.LocalTime.of(18, 0)),
        NOW);
    when(configureVoiceCallsUseCase.configure(any())).thenReturn(bot);

    mvc.perform(put("/api/bots/b_1/voice-calls").with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"enabled\":true,\"greetingName\":\"Ana\",\"transferDays\":[],"
                + "\"transferFrom\":\"09:00\",\"transferTo\":\"18:00\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.voicemailStatus").value("PENDING"))
        .andExpect(jsonPath("$.voicemailScript").value(
            org.hamcrest.Matchers.startsWith("Hola, has llamado a Concierge. Soy Ana,")))
        .andExpect(jsonPath("$.voicemailMediaId").doesNotExist())
        .andExpect(jsonPath("$.voicemailError").doesNotExist());
  }

  @Test
  void reapplyVoicemailReturnsTheUpdatedBot() throws Exception {
    Bot bot = Bot.create(BotId.of("b_1"), USER, "Concierge", "Friendly", NOW);
    bot.attachWhatsappPhoneNumber("PNID_1", "+15551234567", NOW);
    bot.setCapabilities(List.of(Bot.CAPABILITY_VOICE_CALLS), NOW);
    bot.requestVoicemailReapply(NOW);
    bot.completeVoicemail("2099661450928225", NOW.plusSeconds(20));
    when(provisionVoicemailUseCase.reapply(USER, BotId.of("b_1"))).thenReturn(bot);

    mvc.perform(post("/api/bots/b_1/voice-calls/voicemail/reapply").with(csrf()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.voicemailStatus").value("READY"))
        .andExpect(jsonPath("$.voicemailMediaId").value("2099661450928225"))
        .andExpect(jsonPath("$.voicemailConfiguredAt").value(NOW.plusSeconds(20).toString()));

    verify(provisionVoicemailUseCase).reapply(USER, BotId.of("b_1"));
  }

  @Test
  void aBotWithoutVoicemailExposesNullStatus() throws Exception {
    Bot bot = Bot.create(BotId.of("b_1"), USER, "Concierge", "Friendly", NOW);
    when(botRepository.findByOwner(USER)).thenReturn(List.of(bot));

    mvc.perform(get("/api/bots"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].voicemailStatus").doesNotExist());
  }

  @Test
  void configureVoiceCallsRejectsIncompleteWindowWhenTransferNumberSet() throws Exception {
    // A transfer number without a complete window must never silently default to "all day" — see
    // VoiceCallSettings' own rationale ("ringing an owner at 22:00 is worse than taking a
    // message"). Blank transferTo here; blank/missing transferFrom is symmetric.
    mvc.perform(put("/api/bots/b_1/voice-calls").with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"enabled\":true,\"greetingName\":\"Ana\",\"transferNumber\":\"+34600111222\","
                + "\"transferDays\":[\"MONDAY\"],\"transferFrom\":\"09:00\",\"transferTo\":\"\"}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error").value("bad_request"));

    verify(configureVoiceCallsUseCase, never()).configure(any());
  }

  @Test
  void configureVoiceCallsReturns403WhenCapabilityNotProvisioned() throws Exception {
    when(configureVoiceCallsUseCase.configure(any()))
        .thenThrow(new CapabilityNotProvisionedException(BotId.of("b_1"), Bot.CAPABILITY_VOICE_CALLS));

    mvc.perform(put("/api/bots/b_1/voice-calls").with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"enabled\":true,\"greetingName\":\"Ana\",\"transferNumber\":\"\","
                + "\"transferDays\":[],\"transferFrom\":\"09:00\",\"transferTo\":\"18:00\"}"))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.error").value("forbidden"));
  }

  @Test
  void listIntegrationsReturnsRowsForOwnedBot() throws Exception {
    Bot bot = Bot.create(BotId.of("b_1"), USER, "Concierge", "Friendly", NOW);
    Integration integration = Integration.placeholder(
        IntegrationId.of("i_1"), BotId.of("b_1"), IntegrationType.GOOGLE_CALENDAR);
    when(botRepository.findById(BotId.of("b_1"))).thenReturn(Optional.of(bot));
    when(integrationRepository.findByBotId(BotId.of("b_1"))).thenReturn(List.of(integration));

    mvc.perform(get("/api/bots/b_1/integrations"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].id").value("i_1"))
        .andExpect(jsonPath("$[0].type").value("GOOGLE_CALENDAR"))
        .andExpect(jsonPath("$[0].enabled").value(false));
  }

  // ── calendar picker (2026-09-05) ──────────────────────────────────────────────────────────

  @Test
  void listIntegrationsExposesTheChosenCalendar() throws Exception {
    Bot bot = Bot.create(BotId.of("b_1"), USER, "Concierge", "Friendly", NOW);
    Integration integration = Integration.placeholder(
        IntegrationId.of("i_1"), BotId.of("b_1"), IntegrationType.GOOGLE_CALENDAR);
    integration.connect(Integration.OAuthTokens.of("acc", "ref", NOW.plusSeconds(3600)));
    integration.chooseCalendar("abc@group.calendar.google.com", "Reservas WhatsApp");
    when(botRepository.findById(BotId.of("b_1"))).thenReturn(Optional.of(bot));
    when(integrationRepository.findByBotId(BotId.of("b_1"))).thenReturn(List.of(integration));

    mvc.perform(get("/api/bots/b_1/integrations"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].calendarId").value("abc@group.calendar.google.com"))
        .andExpect(jsonPath("$[0].calendarName").value("Reservas WhatsApp"));
  }

  @Test
  void listGoogleCalendarsReturnsTheWritableListForTheOwner() throws Exception {
    when(chooseCalendarUseCase.listWritableCalendars(USER, BotId.of("b_1"))).thenReturn(List.of(
        new com.expressai.application.port.out.CalendarGateway.CalendarSummary(
            "owner@example.com", "owner@example.com", true, true),
        new com.expressai.application.port.out.CalendarGateway.CalendarSummary(
            "abc@group.calendar.google.com", "Reservas WhatsApp", false, true)));

    mvc.perform(get("/api/bots/b_1/integrations/google-calendar/calendars"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].id").value("owner@example.com"))
        .andExpect(jsonPath("$[0].primary").value(true))
        .andExpect(jsonPath("$[1].id").value("abc@group.calendar.google.com"))
        .andExpect(jsonPath("$[1].name").value("Reservas WhatsApp"))
        .andExpect(jsonPath("$[1].primary").value(false));
  }

  @Test
  void listGoogleCalendarsIs400WhenNotConnected() throws Exception {
    when(chooseCalendarUseCase.listWritableCalendars(USER, BotId.of("b_1")))
        .thenThrow(new IllegalArgumentException("Google Calendar is not connected"));

    mvc.perform(get("/api/bots/b_1/integrations/google-calendar/calendars"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error").value("bad_request"));
  }

  @Test
  void chooseGoogleCalendarReturnsTheUpdatedIntegration() throws Exception {
    Integration integration = Integration.placeholder(
        IntegrationId.of("i_1"), BotId.of("b_1"), IntegrationType.GOOGLE_CALENDAR);
    integration.connect(Integration.OAuthTokens.of("acc", "ref", NOW.plusSeconds(3600)));
    integration.chooseCalendar("abc@group.calendar.google.com", "Reservas WhatsApp");
    when(chooseCalendarUseCase.chooseCalendar(USER, BotId.of("b_1"), "abc@group.calendar.google.com"))
        .thenReturn(integration);

    mvc.perform(put("/api/bots/b_1/integrations/google-calendar/calendar").with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"calendarId\":\"abc@group.calendar.google.com\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.type").value("GOOGLE_CALENDAR"))
        .andExpect(jsonPath("$.enabled").value(true))
        .andExpect(jsonPath("$.calendarId").value("abc@group.calendar.google.com"))
        .andExpect(jsonPath("$.calendarName").value("Reservas WhatsApp"));
  }

  /** The use case re-validates against the account's writable list; a rejected id is a 400. */
  @Test
  void chooseGoogleCalendarIs400WhenTheIdIsNotOnTheWritableList() throws Exception {
    when(chooseCalendarUseCase.chooseCalendar(USER, BotId.of("b_1"), "shared@group.calendar.google.com"))
        .thenThrow(new IllegalArgumentException("calendar is not on the connected account's writable list"));

    mvc.perform(put("/api/bots/b_1/integrations/google-calendar/calendar").with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"calendarId\":\"shared@group.calendar.google.com\"}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error").value("bad_request"));
  }

  @Test
  void chooseGoogleCalendarRejectsABlankIdBeforeReachingTheUseCase() throws Exception {
    mvc.perform(put("/api/bots/b_1/integrations/google-calendar/calendar").with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"calendarId\":\"\"}"))
        .andExpect(status().isBadRequest());
    verifyNoInteractions(chooseCalendarUseCase);
  }

  @Test
  void toggleIntegrationDisablesAndClearsTokens() throws Exception {
    Bot bot = Bot.create(BotId.of("b_1"), USER, "Concierge", "Friendly", NOW);
    Integration integration = Integration.placeholder(
        IntegrationId.of("i_1"), BotId.of("b_1"), IntegrationType.GMAIL);
    integration.connect(Integration.OAuthTokens.of("acc", "ref", NOW.plusSeconds(3600)));
    when(botRepository.findById(BotId.of("b_1"))).thenReturn(Optional.of(bot));
    when(integrationRepository.findByBotIdAndType(BotId.of("b_1"), IntegrationType.GMAIL))
        .thenReturn(Optional.of(integration));
    when(integrationRepository.save(any())).thenReturn(integration);

    mvc.perform(put("/api/bots/b_1/integrations").with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"type\":\"GMAIL\",\"enabled\":false}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.enabled").value(false));
  }

  @Test
  void toggleIntegrationRejectsEnableTrue() throws Exception {
    Bot bot = Bot.create(BotId.of("b_1"), USER, "Concierge", "Friendly", NOW);
    when(botRepository.findById(BotId.of("b_1"))).thenReturn(Optional.of(bot));

    mvc.perform(put("/api/bots/b_1/integrations").with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"type\":\"GMAIL\",\"enabled\":true}"))
        .andExpect(status().isBadRequest());
  }

  @Test
  void connectSmtpVerifiesSavesAndEnables() throws Exception {
    Bot bot = Bot.create(BotId.of("b_1"), USER, "Concierge", "Friendly", NOW);
    when(botRepository.findById(BotId.of("b_1"))).thenReturn(Optional.of(bot));
    when(integrationRepository.findByBotIdAndType(BotId.of("b_1"), IntegrationType.SMTP))
        .thenReturn(Optional.empty());
    when(idGenerator.newId()).thenReturn("i_smtp");
    when(integrationRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

    mvc.perform(put("/api/bots/b_1/integrations/smtp").with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"host\":\"smtp.example.com\",\"port\":587,\"username\":\"bot@example.com\","
                + "\"password\":\"secret\",\"fromAddress\":\"bot@example.com\",\"security\":\"STARTTLS\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.type").value("SMTP"))
        .andExpect(jsonPath("$.enabled").value(true))
        .andExpect(jsonPath("$.imapEnabled").value(false));

    verify(smtpMailGateway).verifyConnection(any());
    verify(mailReaderGateway, never()).verifyConnection(any());
  }

  @Test
  void connectSmtpWithImapFieldsVerifiesAndEnablesImap() throws Exception {
    Bot bot = Bot.create(BotId.of("b_1"), USER, "Concierge", "Friendly", NOW);
    when(botRepository.findById(BotId.of("b_1"))).thenReturn(Optional.of(bot));
    when(integrationRepository.findByBotIdAndType(BotId.of("b_1"), IntegrationType.SMTP))
        .thenReturn(Optional.empty());
    when(idGenerator.newId()).thenReturn("i_smtp");
    when(integrationRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

    mvc.perform(put("/api/bots/b_1/integrations/smtp").with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"host\":\"smtp.example.com\",\"port\":587,\"username\":\"bot@example.com\","
                + "\"password\":\"secret\",\"fromAddress\":\"bot@example.com\",\"security\":\"STARTTLS\","
                + "\"imapHost\":\"imap.example.com\",\"imapPort\":993,\"imapSecurity\":\"SSL\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.type").value("SMTP"))
        .andExpect(jsonPath("$.enabled").value(true))
        .andExpect(jsonPath("$.imapEnabled").value(true));

    verify(smtpMailGateway).verifyConnection(any());
    verify(mailReaderGateway).verifyConnection(new Integration.ImapCredentials(
        "imap.example.com", 993, Integration.SmtpSecurity.SSL, "bot@example.com", "secret"));

    org.mockito.ArgumentCaptor<Integration> saved =
        org.mockito.ArgumentCaptor.forClass(Integration.class);
    verify(integrationRepository).save(saved.capture());
    org.junit.jupiter.api.Assertions.assertTrue(saved.getValue().imapEndpoint().isPresent());
  }

  @Test
  void connectSmtpImapVerificationFailureReturnsBadRequestAndSavesNothing() throws Exception {
    Bot bot = Bot.create(BotId.of("b_1"), USER, "Concierge", "Friendly", NOW);
    when(botRepository.findById(BotId.of("b_1"))).thenReturn(Optional.of(bot));
    when(integrationRepository.findByBotIdAndType(BotId.of("b_1"), IntegrationType.SMTP))
        .thenReturn(Optional.empty());
    doThrow(new com.expressai.application.port.out.MailReaderGateway.MailReadException(
            "could not read mailbox on imap.example.com:993",
            new RuntimeException("[AUTHENTICATIONFAILED] Invalid credentials")))
        .when(mailReaderGateway).verifyConnection(any());

    mvc.perform(put("/api/bots/b_1/integrations/smtp").with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"host\":\"smtp.example.com\",\"port\":587,\"username\":\"bot@example.com\","
                + "\"password\":\"secret\",\"fromAddress\":\"bot@example.com\",\"security\":\"STARTTLS\","
                + "\"imapHost\":\"imap.example.com\",\"imapPort\":993,\"imapSecurity\":\"SSL\"}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.message").value(
            org.hamcrest.Matchers.allOf(
                org.hamcrest.Matchers.containsString("IMAP"),
                org.hamcrest.Matchers.containsString("[AUTHENTICATIONFAILED] Invalid credentials"))));

    verify(smtpMailGateway).verifyConnection(any());
    verify(integrationRepository, never()).save(any());
  }

  @Test
  void connectSmtpWithPartialImapFieldsReturnsBadRequest() throws Exception {
    Bot bot = Bot.create(BotId.of("b_1"), USER, "Concierge", "Friendly", NOW);
    when(botRepository.findById(BotId.of("b_1"))).thenReturn(Optional.of(bot));

    mvc.perform(put("/api/bots/b_1/integrations/smtp").with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"host\":\"smtp.example.com\",\"port\":587,\"username\":\"bot@example.com\","
                + "\"password\":\"secret\",\"fromAddress\":\"bot@example.com\",\"security\":\"STARTTLS\","
                + "\"imapHost\":\"imap.example.com\"}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.message").value(
            "imapHost, imapPort and imapSecurity must be set together"));

    verify(integrationRepository, never()).save(any());
  }

  @Test
  void connectSmtpReturnsBadRequestWhenServerUnreachable() throws Exception {
    Bot bot = Bot.create(BotId.of("b_1"), USER, "Concierge", "Friendly", NOW);
    when(botRepository.findById(BotId.of("b_1"))).thenReturn(Optional.of(bot));
    // The gateway wraps JavaMail's failure; the deepest cause is what the owner needs to read
    // ("Read timed out" = wrong port/security or blocked egress, "535 …" = credentials).
    doThrow(new com.expressai.application.port.out.SmtpMailGateway.SmtpSendException(
            "could not connect to SMTP host bad:587",
            new java.net.SocketTimeoutException("Read timed out")))
        .when(smtpMailGateway).verifyConnection(any());

    mvc.perform(put("/api/bots/b_1/integrations/smtp").with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"host\":\"bad\",\"port\":587,\"username\":\"u@example.com\","
                + "\"password\":\"secret\",\"fromAddress\":\"\",\"security\":\"STARTTLS\"}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.message").value(
            org.hamcrest.Matchers.allOf(
                org.hamcrest.Matchers.containsString("Could not connect to the SMTP server"),
                org.hamcrest.Matchers.containsString("Read timed out"))));

    verify(integrationRepository, never()).save(any());
  }

  @Test
  void connectSmtpRejectsInvalidSecurity() throws Exception {
    Bot bot = Bot.create(BotId.of("b_1"), USER, "Concierge", "Friendly", NOW);
    when(botRepository.findById(BotId.of("b_1"))).thenReturn(Optional.of(bot));

    mvc.perform(put("/api/bots/b_1/integrations/smtp").with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"host\":\"smtp.example.com\",\"port\":587,\"username\":\"u@example.com\","
                + "\"password\":\"secret\",\"fromAddress\":\"\",\"security\":\"WAT\"}"))
        .andExpect(status().isBadRequest());
  }

  private static final String IMAP_CONNECT_BODY =
      "{\"host\":\"smtp.example.com\",\"port\":587,\"username\":\"bot@example.com\","
          + "\"password\":\"secret\",\"fromAddress\":\"bot@example.com\",\"security\":\"STARTTLS\","
          + "\"imapHost\":\"imap.example.com\",\"imapPort\":993,\"imapSecurity\":\"SSL\"}";

  @Test
  void connectSmtpWithImapProvisionsReplyAlertTemplateWhenMissing() throws Exception {
    Bot bot = Bot.create(BotId.of("b_1"), USER, "Concierge", "Friendly", NOW);
    bot.setWhatsappBusinessAccountId("waba_1", NOW);
    when(botRepository.findById(BotId.of("b_1"))).thenReturn(Optional.of(bot));
    when(integrationRepository.findByBotIdAndType(BotId.of("b_1"), IntegrationType.SMTP))
        .thenReturn(Optional.empty());
    when(idGenerator.newId()).thenReturn("i_smtp");
    when(integrationRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
    when(whatsappTemplateGateway.listTemplates("waba_1")).thenReturn(List.of());

    mvc.perform(put("/api/bots/b_1/integrations/smtp").with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content(IMAP_CONNECT_BODY))
        .andExpect(status().isOk());

    org.mockito.ArgumentCaptor<WhatsappTemplateGateway.CreateTemplateCommand> captor =
        org.mockito.ArgumentCaptor.forClass(WhatsappTemplateGateway.CreateTemplateCommand.class);
    verify(whatsappTemplateGateway).createTemplate(captor.capture());
    WhatsappTemplateGateway.CreateTemplateCommand command = captor.getValue();
    org.junit.jupiter.api.Assertions.assertEquals("waba_1", command.wabaId());
    org.junit.jupiter.api.Assertions.assertEquals(
        DetectEmailRepliesService.OWNER_REPLY_ALERT_TEMPLATE, command.name());
    org.junit.jupiter.api.Assertions.assertEquals("es", command.language());
    org.junit.jupiter.api.Assertions.assertEquals(
        WhatsappTemplateGateway.TemplateCategory.UTILITY, command.category());
    org.junit.jupiter.api.Assertions.assertEquals(1, command.components().size());
    WhatsappTemplateGateway.Component body = command.components().get(0);
    org.junit.jupiter.api.Assertions.assertEquals("BODY", body.type());
    org.junit.jupiter.api.Assertions.assertEquals(
        "📬 {{1}} ha respondido a un email de tu asistente: \"{{2}}\". Escríbeme y te la leo.",
        body.text());
    org.junit.jupiter.api.Assertions.assertEquals(
        List.of("proveedor@example.com", "Re: Pedido"), body.example());
  }

  @Test
  void connectSmtpWithImapSkipsProvisioningWhenTemplateAlreadyListed() throws Exception {
    Bot bot = Bot.create(BotId.of("b_1"), USER, "Concierge", "Friendly", NOW);
    bot.setWhatsappBusinessAccountId("waba_1", NOW);
    when(botRepository.findById(BotId.of("b_1"))).thenReturn(Optional.of(bot));
    when(integrationRepository.findByBotIdAndType(BotId.of("b_1"), IntegrationType.SMTP))
        .thenReturn(Optional.empty());
    when(idGenerator.newId()).thenReturn("i_smtp");
    when(integrationRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
    when(whatsappTemplateGateway.listTemplates("waba_1")).thenReturn(List.of(
        new WhatsappTemplateGateway.TemplateSummary(
            "tpl_1", DetectEmailRepliesService.OWNER_REPLY_ALERT_TEMPLATE, "APPROVED",
            "UTILITY", "es")));

    mvc.perform(put("/api/bots/b_1/integrations/smtp").with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content(IMAP_CONNECT_BODY))
        .andExpect(status().isOk());

    verify(whatsappTemplateGateway, never()).createTemplate(any());
  }

  /** M1: the existence check must match on name AND language, exactly like
   *  {@code DetectEmailRepliesService#templateApproved} does — otherwise a bot that switches from
   *  es to en never gets its own en template provisioned, because an es row with the same name
   *  already "exists". */
  @Test
  void connectSmtpWithImapProvisionsTheMissingLanguageEvenWhenAnotherLanguageIsAlreadyListed()
      throws Exception {
    Bot bot = Bot.create(BotId.of("b_1"), USER, "Concierge", "Friendly", NOW);
    bot.setWhatsappBusinessAccountId("waba_1", NOW);
    bot.setLanguage("en", NOW);
    when(botRepository.findById(BotId.of("b_1"))).thenReturn(Optional.of(bot));
    when(integrationRepository.findByBotIdAndType(BotId.of("b_1"), IntegrationType.SMTP))
        .thenReturn(Optional.empty());
    when(idGenerator.newId()).thenReturn("i_smtp");
    when(integrationRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
    when(whatsappTemplateGateway.listTemplates("waba_1")).thenReturn(List.of(
        new WhatsappTemplateGateway.TemplateSummary(
            "tpl_1", DetectEmailRepliesService.OWNER_REPLY_ALERT_TEMPLATE, "APPROVED",
            "UTILITY", "es")));

    mvc.perform(put("/api/bots/b_1/integrations/smtp").with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content(IMAP_CONNECT_BODY))
        .andExpect(status().isOk());

    org.mockito.ArgumentCaptor<WhatsappTemplateGateway.CreateTemplateCommand> captor =
        org.mockito.ArgumentCaptor.forClass(WhatsappTemplateGateway.CreateTemplateCommand.class);
    verify(whatsappTemplateGateway).createTemplate(captor.capture());
    org.junit.jupiter.api.Assertions.assertEquals("en", captor.getValue().language());
  }

  @Test
  void connectSmtpWithImapAndNoWabaSkipsProvisioningButStillSucceeds() throws Exception {
    Bot bot = Bot.create(BotId.of("b_1"), USER, "Concierge", "Friendly", NOW);
    when(botRepository.findById(BotId.of("b_1"))).thenReturn(Optional.of(bot));
    when(integrationRepository.findByBotIdAndType(BotId.of("b_1"), IntegrationType.SMTP))
        .thenReturn(Optional.empty());
    when(idGenerator.newId()).thenReturn("i_smtp");
    when(integrationRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

    mvc.perform(put("/api/bots/b_1/integrations/smtp").with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content(IMAP_CONNECT_BODY))
        .andExpect(status().isOk());

    verifyNoInteractions(whatsappTemplateGateway);
  }

  @Test
  void connectSmtpWithImapProvisioningFailureStillSucceeds() throws Exception {
    Bot bot = Bot.create(BotId.of("b_1"), USER, "Concierge", "Friendly", NOW);
    bot.setWhatsappBusinessAccountId("waba_1", NOW);
    when(botRepository.findById(BotId.of("b_1"))).thenReturn(Optional.of(bot));
    when(integrationRepository.findByBotIdAndType(BotId.of("b_1"), IntegrationType.SMTP))
        .thenReturn(Optional.empty());
    when(idGenerator.newId()).thenReturn("i_smtp");
    when(integrationRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
    doThrow(new RuntimeException("boom")).when(whatsappTemplateGateway).listTemplates("waba_1");

    mvc.perform(put("/api/bots/b_1/integrations/smtp").with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content(IMAP_CONNECT_BODY))
        .andExpect(status().isOk());
  }

  @Test
  void connectSmtpWithoutImapFieldsMakesNoTemplateGatewayCalls() throws Exception {
    Bot bot = Bot.create(BotId.of("b_1"), USER, "Concierge", "Friendly", NOW);
    bot.setWhatsappBusinessAccountId("waba_1", NOW);
    when(botRepository.findById(BotId.of("b_1"))).thenReturn(Optional.of(bot));
    when(integrationRepository.findByBotIdAndType(BotId.of("b_1"), IntegrationType.SMTP))
        .thenReturn(Optional.empty());
    when(idGenerator.newId()).thenReturn("i_smtp");
    when(integrationRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

    mvc.perform(put("/api/bots/b_1/integrations/smtp").with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"host\":\"smtp.example.com\",\"port\":587,\"username\":\"bot@example.com\","
                + "\"password\":\"secret\",\"fromAddress\":\"bot@example.com\",\"security\":\"STARTTLS\"}"))
        .andExpect(status().isOk());

    verifyNoInteractions(whatsappTemplateGateway);
  }

  /** A bot already connected via {@code connectSmtp} with username {@code bot@example.com} /
   *  password {@code secret} — the fixture {@code enableImap}/{@code disableImap} tests reuse to
   *  confirm the IMAP login is single-sourced from the stored SMTP credentials. */
  private Integration smtpIntegration() {
    Integration integration = Integration.placeholder(
        IntegrationId.of("i_smtp"), BotId.of("b_1"), IntegrationType.SMTP);
    integration.connectSmtp(new Integration.SmtpCredentials(
        "smtp.example.com", 587, "bot@example.com", "secret",
        Email.of("bot@example.com"), Integration.SmtpSecurity.STARTTLS));
    return integration;
  }

  @Test
  void enableImapVerifiesSavesAndProvisionsTemplate() throws Exception {
    Bot bot = Bot.create(BotId.of("b_1"), USER, "Concierge", "Friendly", NOW);
    bot.setWhatsappBusinessAccountId("waba_1", NOW);
    when(botRepository.findById(BotId.of("b_1"))).thenReturn(Optional.of(bot));
    when(integrationRepository.findByBotIdAndType(BotId.of("b_1"), IntegrationType.SMTP))
        .thenReturn(Optional.of(smtpIntegration()));
    when(integrationRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
    when(whatsappTemplateGateway.listTemplates("waba_1")).thenReturn(List.of());

    mvc.perform(put("/api/bots/b_1/integrations/smtp/imap").with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"imapHost\":\"imap.example.com\",\"imapPort\":993,\"imapSecurity\":\"SSL\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.imapEnabled").value(true));

    verify(mailReaderGateway).verifyConnection(new Integration.ImapCredentials(
        "imap.example.com", 993, Integration.SmtpSecurity.SSL, "bot@example.com", "secret"));

    org.mockito.ArgumentCaptor<Integration> saved =
        org.mockito.ArgumentCaptor.forClass(Integration.class);
    verify(integrationRepository).save(saved.capture());
    org.junit.jupiter.api.Assertions.assertTrue(saved.getValue().imapEndpoint().isPresent());

    verify(whatsappTemplateGateway).createTemplate(any());
  }

  @Test
  void enableImapWithoutEnabledSmtpRowReturnsBadRequest() throws Exception {
    Bot bot = Bot.create(BotId.of("b_1"), USER, "Concierge", "Friendly", NOW);
    when(botRepository.findById(BotId.of("b_1"))).thenReturn(Optional.of(bot));
    when(integrationRepository.findByBotIdAndType(BotId.of("b_1"), IntegrationType.SMTP))
        .thenReturn(Optional.empty());

    mvc.perform(put("/api/bots/b_1/integrations/smtp/imap").with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"imapHost\":\"imap.example.com\",\"imapPort\":993,\"imapSecurity\":\"SSL\"}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.message").value(
            "Connect an email account with an app password first"));

    Integration disabled = smtpIntegration();
    disabled.disconnect();
    when(integrationRepository.findByBotIdAndType(BotId.of("b_1"), IntegrationType.SMTP))
        .thenReturn(Optional.of(disabled));

    mvc.perform(put("/api/bots/b_1/integrations/smtp/imap").with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"imapHost\":\"imap.example.com\",\"imapPort\":993,\"imapSecurity\":\"SSL\"}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.message").value(
            "Connect an email account with an app password first"));

    verify(integrationRepository, never()).save(any());
    verifyNoInteractions(mailReaderGateway);
  }

  @Test
  void enableImapVerificationFailureReturnsBadRequestAndSavesNothing() throws Exception {
    Bot bot = Bot.create(BotId.of("b_1"), USER, "Concierge", "Friendly", NOW);
    when(botRepository.findById(BotId.of("b_1"))).thenReturn(Optional.of(bot));
    when(integrationRepository.findByBotIdAndType(BotId.of("b_1"), IntegrationType.SMTP))
        .thenReturn(Optional.of(smtpIntegration()));
    doThrow(new com.expressai.application.port.out.MailReaderGateway.MailReadException(
            "could not read mailbox on imap.example.com:993",
            new java.net.SocketTimeoutException("connect timed out")))
        .when(mailReaderGateway).verifyConnection(any());

    mvc.perform(put("/api/bots/b_1/integrations/smtp/imap").with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"imapHost\":\"imap.example.com\",\"imapPort\":993,\"imapSecurity\":\"SSL\"}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.message").value(
            org.hamcrest.Matchers.allOf(
                org.hamcrest.Matchers.containsString("IMAP"),
                org.hamcrest.Matchers.containsString("connect timed out"))));

    verify(integrationRepository, never()).save(any());
  }

  @Test
  void enableImapRejectsInvalidSecurity() throws Exception {
    Bot bot = Bot.create(BotId.of("b_1"), USER, "Concierge", "Friendly", NOW);
    when(botRepository.findById(BotId.of("b_1"))).thenReturn(Optional.of(bot));
    when(integrationRepository.findByBotIdAndType(BotId.of("b_1"), IntegrationType.SMTP))
        .thenReturn(Optional.of(smtpIntegration()));

    mvc.perform(put("/api/bots/b_1/integrations/smtp/imap").with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"imapHost\":\"imap.example.com\",\"imapPort\":993,\"imapSecurity\":\"WAT\"}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.message").value("imapSecurity must be one of NONE, STARTTLS, SSL"));

    verify(integrationRepository, never()).save(any());
    verifyNoInteractions(mailReaderGateway);
  }

  @Test
  void enableImapReturns403WhenNotOwner() throws Exception {
    Bot bot = Bot.create(BotId.of("b_1"), UserId.of("u_other"), "Concierge", "Friendly", NOW);
    when(botRepository.findById(BotId.of("b_1"))).thenReturn(Optional.of(bot));

    mvc.perform(put("/api/bots/b_1/integrations/smtp/imap").with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"imapHost\":\"imap.example.com\",\"imapPort\":993,\"imapSecurity\":\"SSL\"}"))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.error").value("forbidden"));

    verifyNoInteractions(mailReaderGateway);
    verify(integrationRepository, never()).save(any());
  }

  @Test
  void disableImapClearsEndpointAndKeepsSmtpCredentials() throws Exception {
    Bot bot = Bot.create(BotId.of("b_1"), USER, "Concierge", "Friendly", NOW);
    when(botRepository.findById(BotId.of("b_1"))).thenReturn(Optional.of(bot));
    Integration integration = smtpIntegration();
    integration.enableImap(
        new Integration.ImapEndpoint("imap.example.com", 993, Integration.SmtpSecurity.SSL));
    when(integrationRepository.findByBotIdAndType(BotId.of("b_1"), IntegrationType.SMTP))
        .thenReturn(Optional.of(integration));
    when(integrationRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

    mvc.perform(delete("/api/bots/b_1/integrations/smtp/imap").with(csrf()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.imapEnabled").value(false));

    org.mockito.ArgumentCaptor<Integration> saved =
        org.mockito.ArgumentCaptor.forClass(Integration.class);
    verify(integrationRepository).save(saved.capture());
    org.junit.jupiter.api.Assertions.assertTrue(saved.getValue().imapEndpoint().isEmpty());
    org.junit.jupiter.api.Assertions.assertTrue(saved.getValue().smtpCredentials().isPresent());
  }

  @Test
  void disableImapReturns403WhenNotOwner() throws Exception {
    Bot bot = Bot.create(BotId.of("b_1"), UserId.of("u_other"), "Concierge", "Friendly", NOW);
    when(botRepository.findById(BotId.of("b_1"))).thenReturn(Optional.of(bot));

    mvc.perform(delete("/api/bots/b_1/integrations/smtp/imap").with(csrf()))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.error").value("forbidden"));

    verifyNoInteractions(mailReaderGateway);
    verify(integrationRepository, never()).save(any());
  }

  @Test
  void disableImapOnRowWithoutImapStillReturnsOk() throws Exception {
    Bot bot = Bot.create(BotId.of("b_1"), USER, "Concierge", "Friendly", NOW);
    when(botRepository.findById(BotId.of("b_1"))).thenReturn(Optional.of(bot));
    when(integrationRepository.findByBotIdAndType(BotId.of("b_1"), IntegrationType.SMTP))
        .thenReturn(Optional.of(smtpIntegration()));
    when(integrationRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

    mvc.perform(delete("/api/bots/b_1/integrations/smtp/imap").with(csrf()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.imapEnabled").value(false));
  }
}
