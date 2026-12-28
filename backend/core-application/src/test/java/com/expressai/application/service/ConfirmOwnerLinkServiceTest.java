package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.expressai.application.port.in.ConfirmOwnerLinkUseCase.LinkPreview;
import com.expressai.application.port.out.AccountSecurityNotifier;
import com.expressai.application.port.out.BotAdminLinkCodeRepository;
import com.expressai.application.port.out.BotAdminLinkCodeRepository.PendingConfirmation;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.application.port.out.UserRepository;
import com.expressai.application.port.out.WhatsappGateway;
import com.expressai.application.port.out.WhatsappTemplateGateway;
import com.expressai.application.service.support.AdminLinkAlerts;
import com.expressai.application.service.support.ManagerNumber;
import com.expressai.application.service.support.OwnerPhoneTeardown;
import com.expressai.application.service.support.ProposalDecisions;
import com.expressai.application.service.support.LinkTokens;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.entity.User;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.Email;
import com.expressai.domain.valuetype.WhatsappJid;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ConfirmOwnerLinkServiceTest {

  private static final Instant NOW = Instant.parse("2026-04-26T15:00:00Z");
  private static final UserId OWNER = UserId.of("u-1");
  private static final BotId BOT_ID = BotId.of("bot-1");
  private static final String PHONE_NUMBER_ID = "PHONE_NUMBER_ID_123";
  private static final String TOKEN = "the-emailed-token";
  private static final String TOKEN_HASH = LinkTokens.sha256Hex(TOKEN);
  private static final WhatsappJid SENDER = WhatsappJid.of("5511999999999@s.whatsapp.net");

  @Mock private BotAdminLinkCodeRepository codes;
  @Mock private BotRepository bots;
  @Mock private ConversationRepository conversations;
  @Mock private WhatsappGateway whatsapp;
  @Mock private IdGenerator ids;
  @Mock private Clock clock;
  @Mock private WhatsappTemplateGateway templates;
  @Mock private UserRepository users;
  @Mock private AccountSecurityNotifier notifier;
  @Mock private com.expressai.application.port.out.OneShotReminderRepository reminders;
  @Mock private com.expressai.application.port.out.AssistantProposalRepository proposals;
  @Mock private com.expressai.application.port.out.OwnerActionLogRepository ledger;
  @Mock private com.expressai.application.port.out.OwnerTaskRepository tasks;

  private ConfirmOwnerLinkService service;

  @BeforeEach
  void setUp() {
    lenient().when(users.findById(OWNER))
        .thenReturn(Optional.of(User.newSignup(OWNER, Email.of("login@example.com"), NOW)));
    lenient().when(codes.consumePending(any(), eq(TOKEN_HASH), eq(NOW))).thenReturn(true);
    service = new ConfirmOwnerLinkService(
        codes, bots, conversations, whatsapp, ids, clock, templates,
        new AdminLinkAlerts(users, notifier, "https://app.example.test"),
        new OwnerPhoneTeardown(conversations, reminders,
            new ProposalDecisions(proposals, ledger, () -> "log"), tasks), OwnerFixtures.OFF, (id, change) -> change.get());
  }

  private Bot bot() {
    Bot bot = Bot.create(BOT_ID, OWNER, "Helper", "Friendly", NOW.minusSeconds(86400));
    bot.attachWhatsappPhoneNumber(PHONE_NUMBER_ID, "+15551234567", NOW.minusSeconds(86400));
    return bot;
  }

  @Test
  void confirmLinksTheBotDeletesRowAndAnnouncesOnTheThread() {
    when(clock.now()).thenReturn(NOW);
    when(codes.findPendingByTokenHash(TOKEN_HASH, NOW))
        .thenReturn(Optional.of(new PendingConfirmation(BOT_ID, "5511999999999")));
    Bot bot = bot();
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));
    Conversation thread = Conversation.start(ConversationId.of("c-1"), BOT_ID, SENDER, NOW);
    when(conversations.findByBotIdAndJid(BOT_ID, SENDER)).thenReturn(Optional.of(thread));
    when(ids.newId()).thenReturn("msg-1");

    Optional<LinkPreview> result = service.confirm(TOKEN);

    assertThat(result).isPresent();
    assertThat(result.get().botName()).isEqualTo("Helper");
    assertThat(result.get().maskedPhone()).endsWith("999");
    assertThat(result.get().maskedPhone()).doesNotContain("5511999");
    assertThat(bot.hasVerifiedAdminPhone()).isTrue();
    assertThat(bot.adminPhone()).contains("5511999999999");
    verify(bots).save(bot);
    verify(codes).consumePending(any(), eq(TOKEN_HASH), eq(NOW));
    assertThat(thread.isOwnerAdmin()).isTrue();
    verify(conversations).save(thread);
    ArgumentCaptor<String> text = ArgumentCaptor.forClass(String.class);
    verify(whatsapp).sendText(eq(PHONE_NUMBER_ID), eq(SENDER), text.capture());
    assertThat(text.getValue()).contains("✅");
    assertThat(thread.messages().get(thread.messages().size() - 1).content())
        .isEqualTo(text.getValue());
    // The account's LOGIN address hears about it, never only the bot's own mailbox.
    ArgumentCaptor<String> body = ArgumentCaptor.forClass(String.class);
    verify(notifier).send(eq("login@example.com"), anyString(), body.capture());
    org.mockito.Mockito.verifyNoMoreInteractions(notifier);
    assertThat(body.getValue()).contains("999").doesNotContain("5511999")
        .contains("https://app.example.test/dashboard/bots/bot-1/settings")
        .doesNotContain("Sustituye");
  }

  @Test
  void relinkingADifferentPhoneNamesTheReplacedOneInTheAlert() {
    when(clock.now()).thenReturn(NOW);
    when(codes.findPendingByTokenHash(TOKEN_HASH, NOW))
        .thenReturn(Optional.of(new PendingConfirmation(BOT_ID, "5511999999999")));
    Bot bot = bot();
    bot.linkAdminPhone("34670111222", NOW.minusSeconds(86400));
    bot.setNotificationEmail(Email.of("alerts@example.com"), NOW);
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));

    service.confirm(TOKEN);

    ArgumentCaptor<String> body = ArgumentCaptor.forClass(String.class);
    verify(notifier).send(eq("login@example.com"), anyString(), body.capture());
    assertThat(body.getValue()).contains("Sustituye a ••••••••222").doesNotContain("token=");
    verify(notifier).send(eq("alerts@example.com"), anyString(), eq(body.getValue()));
  }

  @Test
  void aFailedAlertEmailDoesNotBreakTheLink() {
    when(clock.now()).thenReturn(NOW);
    when(codes.findPendingByTokenHash(TOKEN_HASH, NOW))
        .thenReturn(Optional.of(new PendingConfirmation(BOT_ID, "5511999999999")));
    Bot bot = bot();
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));
    bot.setNotificationEmail(Email.of("alerts@example.com"), NOW);
    doThrow(new RuntimeException("smtp down")).when(notifier)
        .send(eq("login@example.com"), any(), any());

    assertThat(service.confirm(TOKEN)).isPresent();
    assertThat(bot.hasVerifiedAdminPhone()).isTrue();
    ArgumentCaptor<String> alert = ArgumentCaptor.forClass(String.class);
    verify(notifier).send(eq("alerts@example.com"), anyString(), alert.capture());
    assertThat(alert.getValue()).doesNotContain("token=", "se confirmó desde ese buzón");
  }

  @Test
  void confirmingTheLinkProvisionsActivityAndReminderTemplatesForTheBotsLanguage() {
    when(clock.now()).thenReturn(NOW);
    when(codes.findPendingByTokenHash(TOKEN_HASH, NOW))
        .thenReturn(Optional.of(new PendingConfirmation(BOT_ID, "5511999999999")));
    Bot bot = bot();
    bot.setWhatsappBusinessAccountId("waba-1", NOW);
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));
    Conversation thread = Conversation.start(ConversationId.of("c-1"), BOT_ID, SENDER, NOW);
    when(conversations.findByBotIdAndJid(BOT_ID, SENDER)).thenReturn(Optional.of(thread));
    when(ids.newId()).thenReturn("msg-1");
    when(templates.listTemplates("waba-1")).thenReturn(List.of());

    service.confirm(TOKEN);

    ArgumentCaptor<WhatsappTemplateGateway.CreateTemplateCommand> cmd =
        ArgumentCaptor.forClass(WhatsappTemplateGateway.CreateTemplateCommand.class);
    verify(templates).listTemplates("waba-1");
    verify(templates, times(2)).createTemplate(cmd.capture());
    assertThat(cmd.getAllValues()).extracting(c -> c.name())
        .containsExactly("owner_activity_alert", "owner_reminder");
    assertThat(cmd.getAllValues()).allSatisfy(c -> {
      assertThat(c.language()).isEqualTo("es");
      assertThat(c.category()).isEqualTo(WhatsappTemplateGateway.TemplateCategory.UTILITY);
    });
    assertThat(cmd.getValue().components()).singleElement().satisfies(body -> {
      assertThat(body.type()).isEqualTo("BODY");
      assertThat(body.text()).containsOnlyOnce("{{1}}").doesNotStartWith("{{1}}")
          .doesNotEndWith("{{1}}");
      assertThat(body.example()).hasSize(1);
    });
  }

  @Test
  void anExistingTemplateInTheSameLanguageIsNotRecreated() {
    when(clock.now()).thenReturn(NOW);
    when(codes.findPendingByTokenHash(TOKEN_HASH, NOW))
        .thenReturn(Optional.of(new PendingConfirmation(BOT_ID, "5511999999999")));
    Bot bot = bot();
    bot.setWhatsappBusinessAccountId("waba-1", NOW);
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));
    Conversation thread = Conversation.start(ConversationId.of("c-1"), BOT_ID, SENDER, NOW);
    when(conversations.findByBotIdAndJid(BOT_ID, SENDER)).thenReturn(Optional.of(thread));
    when(ids.newId()).thenReturn("msg-1");
    when(templates.listTemplates("waba-1")).thenReturn(List.of(
        new WhatsappTemplateGateway.TemplateSummary("t-1", "owner_activity_alert", "PENDING",
            "UTILITY", "es"),
        new WhatsappTemplateGateway.TemplateSummary("t-2", "owner_reminder", "APPROVED",
            "UTILITY", "es")));

    service.confirm(TOKEN);

    verify(templates, never()).createTemplate(any());
  }

  @Test
  void theReminderTemplateIsCreatedWhenOnlyTheActivityAlertExists() {
    when(clock.now()).thenReturn(NOW);
    when(codes.findPendingByTokenHash(TOKEN_HASH, NOW))
        .thenReturn(Optional.of(new PendingConfirmation(BOT_ID, "5511999999999")));
    Bot bot = bot();
    bot.setWhatsappBusinessAccountId("waba-1", NOW);
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));
    Conversation thread = Conversation.start(ConversationId.of("c-1"), BOT_ID, SENDER, NOW);
    when(conversations.findByBotIdAndJid(BOT_ID, SENDER)).thenReturn(Optional.of(thread));
    when(ids.newId()).thenReturn("msg-1");
    when(templates.listTemplates("waba-1")).thenReturn(List.of(
        new WhatsappTemplateGateway.TemplateSummary("t-1", "owner_activity_alert", "APPROVED",
            "UTILITY", "es")));

    service.confirm(TOKEN);

    ArgumentCaptor<WhatsappTemplateGateway.CreateTemplateCommand> cmd =
        ArgumentCaptor.forClass(WhatsappTemplateGateway.CreateTemplateCommand.class);
    verify(templates).createTemplate(cmd.capture());
    assertThat(cmd.getValue().name()).isEqualTo("owner_reminder");
    assertThat(cmd.getValue().language()).isEqualTo("es");
  }

  @Test
  void aTemplateFailureDoesNotBreakTheLink() {
    when(clock.now()).thenReturn(NOW);
    when(codes.findPendingByTokenHash(TOKEN_HASH, NOW))
        .thenReturn(Optional.of(new PendingConfirmation(BOT_ID, "5511999999999")));
    Bot bot = bot();
    bot.setWhatsappBusinessAccountId("waba-1", NOW);
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));
    Conversation thread = Conversation.start(ConversationId.of("c-1"), BOT_ID, SENDER, NOW);
    when(conversations.findByBotIdAndJid(BOT_ID, SENDER)).thenReturn(Optional.of(thread));
    when(ids.newId()).thenReturn("msg-1");
    when(templates.listTemplates("waba-1")).thenThrow(new RuntimeException("graph down"));

    assertThat(service.confirm(TOKEN)).isPresent();
  }

  @Test
  void confirmWithUnknownOrExpiredTokenReturnsEmptyAndTouchesNothing() {
    when(clock.now()).thenReturn(NOW);
    when(codes.findPendingByTokenHash(anyString(), eq(NOW))).thenReturn(Optional.empty());

    assertThat(service.confirm("stale-token")).isEmpty();

    verify(bots, never()).save(any());
    verify(codes, never()).delete(any());
    verify(whatsapp, never()).sendText(any(), any(), any());
  }

  @Test
  void previewShowsBotAndMaskedPhoneWithoutLinking() {
    when(clock.now()).thenReturn(NOW);
    when(codes.findPendingByTokenHash(TOKEN_HASH, NOW))
        .thenReturn(Optional.of(new PendingConfirmation(BOT_ID, "5511999999999")));
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot()));

    Optional<LinkPreview> result = service.preview(TOKEN);

    assertThat(result).isPresent();
    assertThat(result.get().botName()).isEqualTo("Helper");
    assertThat(result.get().maskedPhone()).endsWith("999");
    verify(bots, never()).save(any());
    verify(codes, never()).delete(any());
  }

  @Test
  void confirmStillLinksWhenTheThreadIsGoneOrTheSendFails() {
    when(clock.now()).thenReturn(NOW);
    when(codes.findPendingByTokenHash(TOKEN_HASH, NOW))
        .thenReturn(Optional.of(new PendingConfirmation(BOT_ID, "5511999999999")));
    Bot bot = bot();
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));
    when(conversations.findByBotIdAndJid(BOT_ID, SENDER)).thenReturn(Optional.empty());
    doThrow(new RuntimeException("send failed"))
        .when(whatsapp).sendText(any(), any(), any());

    Optional<LinkPreview> result = service.confirm(TOKEN);

    assertThat(result).isPresent();
    assertThat(bot.hasVerifiedAdminPhone()).isTrue();
    verify(bots).save(bot);
    verify(codes).consumePending(any(), eq(TOKEN_HASH), eq(NOW));
  }

  @Test
  void replacingAPhoneEndsWhatTheOldOneLeftRunningBeforeTheNewOneIsBound() {
    when(clock.now()).thenReturn(NOW);
    when(codes.findPendingByTokenHash(TOKEN_HASH, NOW))
        .thenReturn(Optional.of(new PendingConfirmation(BOT_ID, "5511999999999")));
    Bot bot = bot();
    bot.linkAdminPhone("34670111222", NOW.minusSeconds(86400));
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));
    Conversation old = Conversation.start(ConversationId.of("c-old"), BOT_ID,
        WhatsappJid.of("34670111222@s.whatsapp.net"), NOW.minusSeconds(86400));
    old.markOwnerAdmin();
    when(conversations.findAllByBotIdAndKind(BOT_ID,
        com.expressai.domain.enums.ConversationKind.OWNER_ADMIN)).thenReturn(List.of(old));

    service.confirm(TOKEN);

    org.mockito.InOrder order = org.mockito.Mockito.inOrder(reminders, conversations, proposals, tasks, bots);
    order.verify(reminders).deletePendingByConversation(old.id());
    order.verify(conversations).checkpointAndMarkRead(old.id(), NOW);
    order.verify(proposals).findPendingByThread(old.id());
    order.verify(tasks).findActiveByConversation(old.id());
    order.verify(bots).save(bot);
  }

  @Test
  void confirmingTheSamePhoneAgainKeepsItsRemindersAndProposals() {
    when(clock.now()).thenReturn(NOW);
    when(codes.findPendingByTokenHash(TOKEN_HASH, NOW))
        .thenReturn(Optional.of(new PendingConfirmation(BOT_ID, "5511999999999")));
    Bot bot = bot();
    bot.linkAdminPhone("5511999999999", NOW.minusSeconds(86400));
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));

    service.confirm(TOKEN);

    org.mockito.Mockito.verifyNoInteractions(reminders, proposals, tasks);
  }

  @Test void pendingLegacyTokenExpiresInManagerMode() {
    when(clock.now()).thenReturn(NOW);
    when(codes.findPendingByTokenHash(TOKEN_HASH, NOW))
        .thenReturn(Optional.of(new PendingConfirmation(BOT_ID, "5511999999999")));
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot()));
    var enabled = new ConfirmOwnerLinkService(codes, bots, conversations, whatsapp, ids, clock,
        templates, new AdminLinkAlerts(users, notifier, "https://app.example.test"),
        new OwnerPhoneTeardown(conversations, reminders,
            new ProposalDecisions(proposals, ledger, () -> "log"), tasks),
        new ManagerNumber("meta", "34999", ""), (id, change) -> change.get());
    assertThat(enabled.preview(TOKEN)).isEmpty();
    assertThat(enabled.confirm(TOKEN)).isEmpty();
    verify(codes, never()).consumePending(any(), any(), any());
    verify(bots, never()).save(any());
    org.mockito.Mockito.verifyNoInteractions(whatsapp);
  }

  @Test void confirmationInvalidatedWhileWaitingDoesNotBind() {
    var pending = new PendingConfirmation(BOT_ID, "5511999999999");
    when(clock.now()).thenReturn(NOW);
    when(codes.findPendingByTokenHash(TOKEN_HASH, NOW)).thenReturn(Optional.of(pending));
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot()));
    when(codes.consumePending(pending, TOKEN_HASH, NOW)).thenReturn(false);
    assertThat(service.confirm(TOKEN)).isEmpty();
    verify(bots, never()).save(any());
    verify(codes, never()).delete(any());
  }
}
