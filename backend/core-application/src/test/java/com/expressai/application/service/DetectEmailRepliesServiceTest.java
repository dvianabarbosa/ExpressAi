package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.expressai.application.port.in.DetectEmailRepliesUseCase.Result;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.application.port.out.GoogleOAuthClient;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.application.port.out.IntegrationRepository;
import com.expressai.application.port.out.MailGateway;
import com.expressai.application.port.out.MailReaderGateway;
import com.expressai.application.port.out.MailReaderGateway.MailReadException;
import com.expressai.application.port.out.MailReaderGateway.ReplyHeader;
import com.expressai.application.port.out.MailReaderGateway.SinceResult;
import com.expressai.application.port.out.OwnerSentEmailRepository;
import com.expressai.application.port.out.SmtpMailGateway;
import com.expressai.application.port.out.WhatsappGateway;
import com.expressai.application.port.out.WhatsappGateway.TemplateMessage;
import com.expressai.application.port.out.WhatsappTemplateGateway;
import com.expressai.application.port.out.WhatsappTemplateGateway.TemplateSummary;
import com.expressai.application.service.support.BotEmailSender;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.entity.Integration;
import com.expressai.domain.entity.OwnerSentEmail;
import com.expressai.domain.enums.ConversationKind;
import com.expressai.domain.enums.IntegrationType;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.IntegrationId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.Email;
import com.expressai.domain.valuetype.WhatsappJid;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class DetectEmailRepliesServiceTest {

  private static final Instant NOW = Instant.parse("2026-09-01T10:00:00Z");
  private static final UserId OWNER = UserId.of("owner-1");
  private static final BotId BOT_ID = BotId.of("bot-1");
  private static final ConversationId ADMIN_CONV_ID = ConversationId.of("admin-conv-1");
  private static final WhatsappJid OWNER_JID = WhatsappJid.of("34600111222@s.whatsapp.net");
  private static final String PHONE_NUMBER_ID = "PN_1";
  private static final String WABA_ID = "waba-1";

  @Mock private OwnerSentEmailRepository sentEmails;
  @Mock private BotRepository bots;
  @Mock private IntegrationRepository integrations;
  @Mock private MailReaderGateway mailReader;
  @Mock private ConversationRepository conversations;
  @Mock private WhatsappGateway whatsapp;
  @Mock private WhatsappTemplateGateway templates;
  @Mock private IdGenerator ids;
  @Mock private Clock clock;

  // BotEmailSender is a concrete class (Mockito's inline mock maker can't instrument it on this
  // JDK — see OwnerAgentServiceTest); built for real over mocked collaborators, exactly like that
  // test does, and driven through the same shared `integrations` mock.
  @Mock private MailGateway mail;
  @Mock private SmtpMailGateway smtpMail;
  @Mock private GoogleOAuthClient googleOAuthClient;
  private BotEmailSender emailSender;

  private DetectEmailRepliesService service;

  @BeforeEach
  void setUp() {
    lenient().when(clock.now()).thenReturn(NOW);
    emailSender = new BotEmailSender(integrations, mail, smtpMail, googleOAuthClient, clock);
    service = new DetectEmailRepliesService(
        sentEmails, bots, integrations, emailSender, mailReader, conversations, OwnerFixtures.delivery(conversations, whatsapp, ids),
        templates, ids, clock);
    lenient().when(ids.newId()).thenReturn("m-1");
    lenient().when(conversations.save(any())).thenAnswer(inv -> inv.getArgument(0));
    lenient().when(integrations.save(any())).thenAnswer(inv -> inv.getArgument(0));
    // F5: production now claims a row via the repository's atomic tryMarkNotified instead of the
    // in-memory OwnerSentEmail.markNotified + save, so the mock must be told to "win" the claim by
    // default. Tests exercising the ALREADY_CLAIMED (lost the race) path override this.
    lenient().when(sentEmails.tryMarkNotified(any(), any())).thenReturn(true);
  }

  private static Bot bot(String language) {
    Bot bot = Bot.create(BOT_ID, OWNER, "Ana", "personality", NOW.minusSeconds(1_000_000));
    bot.attachWhatsappPhoneNumber(PHONE_NUMBER_ID, "+34999999999", NOW.minusSeconds(1_000_000));
    bot.setWhatsappBusinessAccountId(WABA_ID, NOW.minusSeconds(1_000_000));
    bot.linkAdminPhone("34600111222", NOW.minusSeconds(1_000_000));
    if (!"es".equals(language)) {
      bot.setLanguage(language, NOW.minusSeconds(1_000_000));
    }
    return bot;
  }

  private static Integration imapIntegration() {
    Integration integration =
        Integration.placeholder(IntegrationId.of("int-1"), BOT_ID, IntegrationType.SMTP);
    integration.connectSmtp(new Integration.SmtpCredentials(
        "smtp.example.com", 587, "user@example.com", "secret",
        Email.of("from@example.com"), Integration.SmtpSecurity.STARTTLS));
    integration.enableImap(
        new Integration.ImapEndpoint("imap.example.com", 993, Integration.SmtpSecurity.SSL));
    return integration;
  }

  /** Owner admin thread whose window is open/closed relative to {@code NOW}, controlled purely by
   *  when the counterpart last messaged in (mirrors {@link Conversation#withinServiceWindow}). */
  private static Conversation ownerConversation(Instant lastInboundAt) {
    Conversation convo = Conversation.start(ADMIN_CONV_ID, BOT_ID, OWNER_JID, NOW.minusSeconds(2_000_000));
    convo.markOwnerAdmin();
    if (lastInboundAt != null) {
      convo.appendUserMessage(com.expressai.domain.id.MessageId.of("owner-in-1"), "hola", lastInboundAt);
    }
    return convo;
  }

  private OwnerSentEmail unrepliedEmail(String messageId, Instant sentAt) {
    return new OwnerSentEmail(messageId, BOT_ID, ADMIN_CONV_ID, "prospect@x.com", "Propuesta", sentAt);
  }

  private void primeBotWithIntegration(Bot bot, Integration integration, Instant since) {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));
    when(integrations.findByBotId(BOT_ID)).thenReturn(List.of(integration));
    when(sentEmails.botIdsWithUnrepliedSince(any())).thenReturn(List.of(BOT_ID));
  }

  @Test
  void matchedReplyMarksRepliedAdvancesWatermarkAndSendsFreeFormAlertWithinTheWindow() {
    Bot bot = bot("es");
    Integration integration = imapIntegration();
    primeBotWithIntegration(bot, integration, NOW.minus(30, ChronoUnit.DAYS));
    OwnerSentEmail sent = unrepliedEmail("<msg-1>", NOW.minusSeconds(3600));
    when(sentEmails.findUnrepliedByBotSince(eq(BOT_ID), any())).thenReturn(List.of(sent));
    ReplyHeader reply = new ReplyHeader(
        "uid:1", "<reply-1>", "cliente@x.com", "Re: Propuesta", NOW, List.of("<msg-1>"));
    when(mailReader.since(eq(integration.imapCredentials().orElseThrow()), eq(null), eq(200)))
        .thenReturn(new SinceResult(List.of(reply), "new-watermark"));
    Conversation ownerConvo = ownerConversation(NOW.minus(1, ChronoUnit.HOURS));
    when(conversations.findByBotIdAndJid(BOT_ID, OWNER_JID))
        .thenReturn(Optional.of(ownerConvo));
    when(sentEmails.findRepliedUnnotifiedByConversation(ADMIN_CONV_ID)).thenReturn(List.of(sent));
    when(whatsapp.sendText(eq(PHONE_NUMBER_ID), eq(OWNER_JID), anyString())).thenReturn("wamid.1");

    Result result = service.run();

    assertThat(sent.isReplied()).isTrue();
    assertThat(sent.replyFrom()).contains("cliente@x.com");
    assertThat(sent.replySubject()).contains("Re: Propuesta");
    verify(sentEmails).tryMarkNotified(sent.messageId(), NOW);

    ArgumentCaptor<Integration> savedIntegration = ArgumentCaptor.forClass(Integration.class);
    verify(integrations).save(savedIntegration.capture());
    assertThat(savedIntegration.getValue().imapWatermark()).contains("new-watermark");

    String expectedText = "📬 cliente@x.com ha respondido al email \"Re: Propuesta\". "
        + "Escríbeme y te la leo.";
    verify(whatsapp).sendText(PHONE_NUMBER_ID, OWNER_JID, expectedText);
    verify(whatsapp, never()).sendTemplate(anyString(), any(), any());
    verify(conversations).attachWabaMessageId(any(), eq("wamid.1"));

    assertThat(result.botsChecked()).isEqualTo(1);
    assertThat(result.repliesDetected()).isEqualTo(1);
    assertThat(result.alertsSent()).isEqualTo(1);
    assertThat(result.alertsHeld()).isEqualTo(0);
    assertThat(result.alertsFailed()).isEqualTo(0);
  }

  /** A send failure AFTER the row is claimed via {@code tryMarkNotified} must count as failed,
   *  not held: the row is consumed (claimed, so it will never be retried) rather than pending,
   *  and conflating the two would make alertsHeld lie to an operator about what is still
   *  outstanding. */
  @Test
  void freeFormSendFailureCountsAsFailedNotHeldAndLeavesTheRowNotified() {
    Bot bot = bot("es");
    Integration integration = imapIntegration();
    primeBotWithIntegration(bot, integration, NOW.minus(30, ChronoUnit.DAYS));
    OwnerSentEmail sent = unrepliedEmail("<msg-1>", NOW.minusSeconds(3600));
    when(sentEmails.findUnrepliedByBotSince(eq(BOT_ID), any())).thenReturn(List.of(sent));
    ReplyHeader reply = new ReplyHeader(
        "uid:1", "<reply-1>", "cliente@x.com", "Re: Propuesta", NOW, List.of("<msg-1>"));
    when(mailReader.since(any(), eq(null), eq(200)))
        .thenReturn(new SinceResult(List.of(reply), "new-watermark"));
    Conversation ownerConvo = ownerConversation(NOW.minus(1, ChronoUnit.HOURS));
    when(conversations.findByBotIdAndJid(BOT_ID, OWNER_JID))
        .thenReturn(Optional.of(ownerConvo));
    when(sentEmails.findRepliedUnnotifiedByConversation(ADMIN_CONV_ID)).thenReturn(List.of(sent));
    when(whatsapp.sendText(any(), any(), anyString()))
        .thenThrow(new RuntimeException("waba 500"));

    Result result = service.run();

    assertThat(sent.isReplied()).isTrue();
    verify(sentEmails, org.mockito.Mockito.description(
            "consumed — the alert must not be retried once the row is claimed"))
        .tryMarkNotified(sent.messageId(), NOW);
    verify(conversations, never()).attachWabaMessageId(any(), any());
    assertThat(result.alertsSent()).isEqualTo(0);
    assertThat(result.alertsHeld()).isEqualTo(0);
    assertThat(result.alertsFailed()).isEqualTo(1);
  }

  /** Template-branch twin of {@link #freeFormSendFailureCountsAsFailedNotHeldAndLeavesTheRowNotified}. */
  @Test
  void templateSendFailureCountsAsFailedNotHeldAndLeavesTheRowNotified() {
    Bot bot = bot("es");
    Integration integration = imapIntegration();
    primeBotWithIntegration(bot, integration, NOW.minus(30, ChronoUnit.DAYS));
    OwnerSentEmail sent = unrepliedEmail("<msg-1>", NOW.minusSeconds(3600));
    when(sentEmails.findUnrepliedByBotSince(eq(BOT_ID), any())).thenReturn(List.of(sent));
    ReplyHeader reply = new ReplyHeader(
        "uid:1", "<reply-1>", "cliente@x.com", "Re: Propuesta", NOW, List.of("<msg-1>"));
    when(mailReader.since(any(), eq(null), eq(200)))
        .thenReturn(new SinceResult(List.of(reply), "new-watermark"));
    Conversation ownerConvo = ownerConversation(NOW.minus(3, ChronoUnit.DAYS));
    when(conversations.findByBotIdAndJid(BOT_ID, OWNER_JID))
        .thenReturn(Optional.of(ownerConvo));
    when(sentEmails.findRepliedUnnotifiedByConversation(ADMIN_CONV_ID)).thenReturn(List.of(sent));
    when(templates.listTemplates(WABA_ID)).thenReturn(List.of(
        new TemplateSummary("t-1", DetectEmailRepliesService.OWNER_REPLY_ALERT_TEMPLATE,
            "APPROVED", "UTILITY", "es", 0, 2, null, List.of(), -1, null, null, List.of(), null)));
    when(whatsapp.sendTemplate(any(), any(), any()))
        .thenThrow(new RuntimeException("waba 500"));

    Result result = service.run();

    assertThat(sent.isReplied()).isTrue();
    verify(sentEmails, org.mockito.Mockito.description(
            "consumed — the alert must not be retried once the row is claimed"))
        .tryMarkNotified(sent.messageId(), NOW);
    verify(conversations, never()).attachWabaMessageId(any(), any());
    assertThat(result.alertsSent()).isEqualTo(0);
    assertThat(result.alertsHeld()).isEqualTo(0);
    assertThat(result.alertsFailed()).isEqualTo(1);
  }

  /** The gap the send-failure tests above didn't cover: a throw from {@code conversations.save}
   *  — AFTER {@code tryMarkNotified} claims the row but BEFORE the WhatsApp call is ever reached —
   *  must still land in {@code alertsFailed}, not {@code alertsHeld}. The row is already consumed
   *  at that point and will never be retried, exactly like a thrown send. */
  @Test
  void conversationSaveFailureAfterMarkNotifiedCountsAsFailedNotHeldAndLeavesTheRowNotified() {
    Bot bot = bot("es");
    Integration integration = imapIntegration();
    primeBotWithIntegration(bot, integration, NOW.minus(30, ChronoUnit.DAYS));
    OwnerSentEmail sent = unrepliedEmail("<msg-1>", NOW.minusSeconds(3600));
    when(sentEmails.findUnrepliedByBotSince(eq(BOT_ID), any())).thenReturn(List.of(sent));
    ReplyHeader reply = new ReplyHeader(
        "uid:1", "<reply-1>", "cliente@x.com", "Re: Propuesta", NOW, List.of("<msg-1>"));
    when(mailReader.since(any(), eq(null), eq(200)))
        .thenReturn(new SinceResult(List.of(reply), "new-watermark"));
    Conversation ownerConvo = ownerConversation(NOW.minus(1, ChronoUnit.HOURS));
    when(conversations.findByBotIdAndJid(BOT_ID, OWNER_JID))
        .thenReturn(Optional.of(ownerConvo));
    when(sentEmails.findRepliedUnnotifiedByConversation(ADMIN_CONV_ID)).thenReturn(List.of(sent));
    // Overrides the lenient default stub from setUp — this is the ONLY conversations.save call on
    // this path, so it's safe to make it throw unconditionally.
    org.mockito.Mockito.doThrow(new RuntimeException("db unavailable")).when(conversations).saveOwnerPost(any());

    Result result = service.run();

    assertThat(sent.isReplied()).isTrue();
    verify(sentEmails, org.mockito.Mockito.description(
            "consumed — the alert must not be retried once the row is claimed"))
        .tryMarkNotified(sent.messageId(), NOW);
    verify(whatsapp, never()).sendText(any(), any(), any());
    verify(whatsapp, never()).sendTemplate(any(), any(), any());
    assertThat(result.alertsSent()).isEqualTo(0);
    assertThat(result.alertsHeld())
        .as("a post-claim failure must never be bucketed as still-pending")
        .isEqualTo(0);
    assertThat(result.alertsFailed()).isEqualTo(1);
  }

  @Test
  void alertTextIsInEnglishWhenTheBotLanguageIsEnglish() {
    Bot bot = bot("en");
    Integration integration = imapIntegration();
    primeBotWithIntegration(bot, integration, NOW.minus(30, ChronoUnit.DAYS));
    OwnerSentEmail sent = unrepliedEmail("<msg-1>", NOW.minusSeconds(3600));
    when(sentEmails.findUnrepliedByBotSince(eq(BOT_ID), any())).thenReturn(List.of(sent));
    ReplyHeader reply = new ReplyHeader(
        "uid:1", "<reply-1>", "client@x.com", "Re: Proposal", NOW, List.of("<msg-1>"));
    when(mailReader.since(any(), eq(null), eq(200)))
        .thenReturn(new SinceResult(List.of(reply), "new-watermark"));
    Conversation ownerConvo = ownerConversation(NOW.minus(1, ChronoUnit.HOURS));
    when(conversations.findByBotIdAndJid(BOT_ID, OWNER_JID))
        .thenReturn(Optional.of(ownerConvo));
    when(sentEmails.findRepliedUnnotifiedByConversation(ADMIN_CONV_ID)).thenReturn(List.of(sent));
    when(whatsapp.sendText(any(), any(), anyString())).thenReturn("wamid.1");

    service.run();

    String expectedText = "📬 client@x.com replied to the email \"Re: Proposal\". "
        + "Message me and I'll read it to you.";
    verify(whatsapp).sendText(PHONE_NUMBER_ID, OWNER_JID, expectedText);
  }

  @Test
  void unknownReferencedIdMarksNothingButStillAdvancesTheWatermark() {
    Bot bot = bot("es");
    Integration integration = imapIntegration();
    primeBotWithIntegration(bot, integration, NOW.minus(30, ChronoUnit.DAYS));
    OwnerSentEmail sent = unrepliedEmail("<msg-1>", NOW.minusSeconds(3600));
    when(sentEmails.findUnrepliedByBotSince(eq(BOT_ID), any())).thenReturn(List.of(sent));
    ReplyHeader reply = new ReplyHeader(
        "uid:1", "<reply-1>", "cliente@x.com", "Otra cosa", NOW, List.of("<unknown-msg-id>"));
    when(mailReader.since(any(), eq(null), eq(200)))
        .thenReturn(new SinceResult(List.of(reply), "new-watermark"));
    when(conversations.findByBotIdAndJid(BOT_ID, OWNER_JID))
        .thenReturn(Optional.of(ownerConversation(null)));
    when(sentEmails.findRepliedUnnotifiedByConversation(ADMIN_CONV_ID)).thenReturn(List.of());

    Result result = service.run();

    assertThat(sent.isReplied()).isFalse();
    verify(sentEmails, never()).save(any());
    ArgumentCaptor<Integration> savedIntegration = ArgumentCaptor.forClass(Integration.class);
    verify(integrations).save(savedIntegration.capture());
    assertThat(savedIntegration.getValue().imapWatermark()).contains("new-watermark");
    verify(whatsapp, never()).sendText(any(), any(), any());
    assertThat(result.repliesDetected()).isEqualTo(0);
  }

  @Test
  void windowClosedWithApprovedTemplateSendsATemplateAlert() {
    Bot bot = bot("es");
    Integration integration = imapIntegration();
    primeBotWithIntegration(bot, integration, NOW.minus(30, ChronoUnit.DAYS));
    OwnerSentEmail sent = unrepliedEmail("<msg-1>", NOW.minusSeconds(3600));
    when(sentEmails.findUnrepliedByBotSince(eq(BOT_ID), any())).thenReturn(List.of(sent));
    ReplyHeader reply = new ReplyHeader(
        "uid:1", "<reply-1>", "cliente@x.com", "Re: Propuesta", NOW, List.of("<msg-1>"));
    when(mailReader.since(any(), eq(null), eq(200)))
        .thenReturn(new SinceResult(List.of(reply), "new-watermark"));
    // Window closed: last inbound contact 3 days ago.
    Conversation ownerConvo = ownerConversation(NOW.minus(3, ChronoUnit.DAYS));
    when(conversations.findByBotIdAndJid(BOT_ID, OWNER_JID))
        .thenReturn(Optional.of(ownerConvo));
    when(sentEmails.findRepliedUnnotifiedByConversation(ADMIN_CONV_ID)).thenReturn(List.of(sent));
    when(templates.listTemplates(WABA_ID)).thenReturn(List.of(
        new TemplateSummary("t-1", DetectEmailRepliesService.OWNER_REPLY_ALERT_TEMPLATE,
            "APPROVED", "UTILITY", "es", 0, 2, null, List.of(), -1, null, null, List.of(), null)));
    when(whatsapp.sendTemplate(eq(PHONE_NUMBER_ID), eq(OWNER_JID), any())).thenReturn("wamid.2");

    Result result = service.run();

    verify(sentEmails).tryMarkNotified(sent.messageId(), NOW);
    ArgumentCaptor<TemplateMessage> template = ArgumentCaptor.forClass(TemplateMessage.class);
    verify(whatsapp).sendTemplate(eq(PHONE_NUMBER_ID), eq(OWNER_JID), template.capture());
    assertThat(template.getValue().name())
        .isEqualTo(DetectEmailRepliesService.OWNER_REPLY_ALERT_TEMPLATE);
    assertThat(template.getValue().languageCode()).isEqualTo("es");
    assertThat(template.getValue().bodyParams()).containsExactly("cliente@x.com", "Re: Propuesta");
    verify(whatsapp, never()).sendText(any(), any(), any());
    assertThat(result.alertsSent()).isEqualTo(1);
    assertThat(result.alertsHeld()).isEqualTo(0);
    assertThat(result.alertsFailed()).isEqualTo(0);
  }

  /** F4: an email with no {@code Subject} header yields {@code ""}, which Meta rejects as an
   *  empty template param — and the rejection used to arrive AFTER {@code markNotified}, so the
   *  alert was consumed and never delivered. The sanitizer substitutes a placeholder instead of
   *  ever handing the template an empty string. */
  @Test
  void windowClosedWithSubjectlessReplySendsThePlaceholderTemplateParam() {
    Bot bot = bot("es");
    Integration integration = imapIntegration();
    primeBotWithIntegration(bot, integration, NOW.minus(30, ChronoUnit.DAYS));
    OwnerSentEmail sent = unrepliedEmail("<msg-1>", NOW.minusSeconds(3600));
    when(sentEmails.findUnrepliedByBotSince(eq(BOT_ID), any())).thenReturn(List.of(sent));
    ReplyHeader reply = new ReplyHeader(
        "uid:1", "<reply-1>", "cliente@x.com", "", NOW, List.of("<msg-1>"));
    when(mailReader.since(any(), eq(null), eq(200)))
        .thenReturn(new SinceResult(List.of(reply), "new-watermark"));
    Conversation ownerConvo = ownerConversation(NOW.minus(3, ChronoUnit.DAYS));
    when(conversations.findByBotIdAndJid(BOT_ID, OWNER_JID))
        .thenReturn(Optional.of(ownerConvo));
    when(sentEmails.findRepliedUnnotifiedByConversation(ADMIN_CONV_ID)).thenReturn(List.of(sent));
    when(templates.listTemplates(WABA_ID)).thenReturn(List.of(
        new TemplateSummary("t-1", DetectEmailRepliesService.OWNER_REPLY_ALERT_TEMPLATE,
            "APPROVED", "UTILITY", "es", 0, 2, null, List.of(), -1, null, null, List.of(), null)));
    when(whatsapp.sendTemplate(eq(PHONE_NUMBER_ID), eq(OWNER_JID), any())).thenReturn("wamid.2");

    Result result = service.run();

    ArgumentCaptor<TemplateMessage> template = ArgumentCaptor.forClass(TemplateMessage.class);
    verify(whatsapp).sendTemplate(eq(PHONE_NUMBER_ID), eq(OWNER_JID), template.capture());
    assertThat(template.getValue().bodyParams())
        .containsExactly("cliente@x.com", "(sin asunto)");
    assertThat(result.alertsSent()).isEqualTo(1);
    assertThat(result.alertsFailed()).isEqualTo(0);
  }

  /** F5: the ingest-side flush ({@code IngestIncomingWhatsappMessageService
   *  #flushHeldEmailReplyAlerts}) and this worker tick both read
   *  {@code findRepliedUnnotifiedByConversation} independently, so both can observe the same
   *  unnotified row before either writes back. When {@code tryMarkNotified} reports that the
   *  other caller already claimed it, this tick must skip the send entirely — not send a second
   *  WhatsApp alert, and not bucket the row as sent, held, or failed. */
  @Test
  void rowAlreadyClaimedByAnotherCallerIsSkippedWithoutSendingOrCountingAnyOutcome() {
    Bot bot = bot("es");
    Integration integration = imapIntegration();
    primeBotWithIntegration(bot, integration, NOW.minus(30, ChronoUnit.DAYS));
    OwnerSentEmail sent = unrepliedEmail("<msg-1>", NOW.minusSeconds(3600));
    when(sentEmails.findUnrepliedByBotSince(eq(BOT_ID), any())).thenReturn(List.of(sent));
    ReplyHeader reply = new ReplyHeader(
        "uid:1", "<reply-1>", "cliente@x.com", "Re: Propuesta", NOW, List.of("<msg-1>"));
    when(mailReader.since(any(), eq(null), eq(200)))
        .thenReturn(new SinceResult(List.of(reply), "new-watermark"));
    Conversation ownerConvo = ownerConversation(NOW.minus(1, ChronoUnit.HOURS));
    when(conversations.findByBotIdAndJid(BOT_ID, OWNER_JID))
        .thenReturn(Optional.of(ownerConvo));
    when(sentEmails.findRepliedUnnotifiedByConversation(ADMIN_CONV_ID)).thenReturn(List.of(sent));
    // Someone else — the ingest-side flush — already won the claim on this row.
    when(sentEmails.tryMarkNotified(sent.messageId(), NOW)).thenReturn(false);

    Result result = service.run();

    verify(whatsapp, never()).sendText(any(), any(), any());
    verify(whatsapp, never()).sendTemplate(any(), any(), any());
    verify(conversations, never()).save(any());
    assertThat(result.alertsSent()).isEqualTo(0);
    assertThat(result.alertsHeld()).isEqualTo(0);
    assertThat(result.alertsFailed()).isEqualTo(0);
  }

  @Test
  void windowClosedWithPendingTemplateHoldsTheAlert() {
    Bot bot = bot("es");
    Integration integration = imapIntegration();
    primeBotWithIntegration(bot, integration, NOW.minus(30, ChronoUnit.DAYS));
    OwnerSentEmail sent = unrepliedEmail("<msg-1>", NOW.minusSeconds(3600));
    when(sentEmails.findUnrepliedByBotSince(eq(BOT_ID), any())).thenReturn(List.of(sent));
    ReplyHeader reply = new ReplyHeader(
        "uid:1", "<reply-1>", "cliente@x.com", "Re: Propuesta", NOW, List.of("<msg-1>"));
    when(mailReader.since(any(), eq(null), eq(200)))
        .thenReturn(new SinceResult(List.of(reply), "new-watermark"));
    Conversation ownerConvo = ownerConversation(NOW.minus(3, ChronoUnit.DAYS));
    when(conversations.findByBotIdAndJid(BOT_ID, OWNER_JID))
        .thenReturn(Optional.of(ownerConvo));
    when(sentEmails.findRepliedUnnotifiedByConversation(ADMIN_CONV_ID)).thenReturn(List.of(sent));
    when(templates.listTemplates(WABA_ID)).thenReturn(List.of(
        new TemplateSummary("t-1", DetectEmailRepliesService.OWNER_REPLY_ALERT_TEMPLATE,
            "PENDING", "UTILITY", "es", 0, 2, null, List.of(), -1, null, null, List.of(), null)));

    Result result = service.run();

    assertThat(sent.isReplied()).isTrue();
    assertThat(sent.notifiedAt()).isEmpty();
    verify(whatsapp, never()).sendTemplate(any(), any(), any());
    verify(whatsapp, never()).sendText(any(), any(), any());
    assertThat(result.alertsSent()).isEqualTo(0);
    assertThat(result.alertsHeld()).isEqualTo(1);
    assertThat(result.alertsFailed()).isEqualTo(0);
  }

  @Test
  void windowClosedWithNoTemplateAtAllHoldsTheAlert() {
    Bot bot = bot("es");
    Integration integration = imapIntegration();
    primeBotWithIntegration(bot, integration, NOW.minus(30, ChronoUnit.DAYS));
    OwnerSentEmail sent = unrepliedEmail("<msg-1>", NOW.minusSeconds(3600));
    when(sentEmails.findUnrepliedByBotSince(eq(BOT_ID), any())).thenReturn(List.of(sent));
    ReplyHeader reply = new ReplyHeader(
        "uid:1", "<reply-1>", "cliente@x.com", "Re: Propuesta", NOW, List.of("<msg-1>"));
    when(mailReader.since(any(), eq(null), eq(200)))
        .thenReturn(new SinceResult(List.of(reply), "new-watermark"));
    Conversation ownerConvo = ownerConversation(NOW.minus(3, ChronoUnit.DAYS));
    when(conversations.findByBotIdAndJid(BOT_ID, OWNER_JID))
        .thenReturn(Optional.of(ownerConvo));
    when(sentEmails.findRepliedUnnotifiedByConversation(ADMIN_CONV_ID)).thenReturn(List.of(sent));
    when(templates.listTemplates(WABA_ID)).thenReturn(List.of());

    Result result = service.run();

    assertThat(sent.notifiedAt()).isEmpty();
    verify(whatsapp, never()).sendTemplate(any(), any(), any());
    verify(whatsapp, never()).sendText(any(), any(), any());
    assertThat(result.alertsHeld()).isEqualTo(1);
    assertThat(result.alertsFailed()).isEqualTo(0);
  }

  @Test
  void mailReadExceptionForOneBotDoesNotStopOthers() {
    BotId botA = BotId.of("bot-a");
    BotId botB = BotId.of("bot-b");
    Bot a = Bot.create(botA, OWNER, "A", "p", NOW.minusSeconds(1_000_000));
    a.attachWhatsappPhoneNumber("PN_A", "+34000000001", NOW.minusSeconds(1_000_000));
    Bot b = Bot.create(botB, OWNER, "B", "p", NOW.minusSeconds(1_000_000));
    b.attachWhatsappPhoneNumber("PN_B", "+34000000002", NOW.minusSeconds(1_000_000));

    Integration integrationA =
        Integration.placeholder(IntegrationId.of("int-a"), botA, IntegrationType.SMTP);
    integrationA.connectSmtp(new Integration.SmtpCredentials(
        "smtp.a.com", 587, "a@a.com", "secret", Email.of("a@a.com"), Integration.SmtpSecurity.STARTTLS));
    integrationA.enableImap(new Integration.ImapEndpoint("imap.a.com", 993, Integration.SmtpSecurity.SSL));
    Integration integrationB =
        Integration.placeholder(IntegrationId.of("int-b"), botB, IntegrationType.SMTP);
    integrationB.connectSmtp(new Integration.SmtpCredentials(
        "smtp.b.com", 587, "b@b.com", "secret", Email.of("b@b.com"), Integration.SmtpSecurity.STARTTLS));
    integrationB.enableImap(new Integration.ImapEndpoint("imap.b.com", 993, Integration.SmtpSecurity.SSL));

    when(sentEmails.botIdsWithUnrepliedSince(any())).thenReturn(List.of(botA, botB));
    when(integrations.findByBotId(botA)).thenReturn(List.of(integrationA));
    when(integrations.findByBotId(botB)).thenReturn(List.of(integrationB));
    when(bots.findById(botB)).thenReturn(Optional.of(b));
    when(sentEmails.findUnrepliedByBotSince(eq(botB), any())).thenReturn(List.of());
    when(mailReader.since(eq(integrationA.imapCredentials().orElseThrow()), any(), eq(200)))
        .thenThrow(new MailReadException("imap connection refused", null));
    when(mailReader.since(eq(integrationB.imapCredentials().orElseThrow()), any(), eq(200)))
        .thenReturn(new SinceResult(List.of(), "wm-b"));

    Result result = service.run();

    ArgumentCaptor<Integration> saved = ArgumentCaptor.forClass(Integration.class);
    verify(integrations).save(saved.capture());
    assertThat(saved.getValue().botId()).isEqualTo(botB);
    assertThat(saved.getValue().imapWatermark()).contains("wm-b");
    assertThat(result.botsChecked()).isEqualTo(2);
  }

  @Test
  void botWhoseImapWasDisconnectedSinceSendingIsSkippedWithoutError() {
    Bot bot = bot("es");
    when(sentEmails.botIdsWithUnrepliedSince(any())).thenReturn(List.of(BOT_ID));
    when(integrations.findByBotId(BOT_ID)).thenReturn(List.of());

    Result result = service.run();

    verify(mailReader, never()).since(any(), any(), anyInt());
    verify(bots, never()).findById(any());
    assertThat(result.botsChecked()).isEqualTo(0);
    assertThat(result.repliesDetected()).isEqualTo(0);
    assertThat(result.alertsSent()).isEqualTo(0);
    assertThat(result.alertsHeld()).isEqualTo(0);
    assertThat(result.alertsFailed()).isEqualTo(0);
  }

  @Test
  void aReplyToAnEmailSentFromTheDashboardIsPostedThereWithNoNumber() {
    Bot numberless = Bot.create(BOT_ID, OWNER, "Ana", "personality", NOW.minusSeconds(1_000_000));
    Integration integration = imapIntegration();
    primeBotWithIntegration(numberless, integration, NOW.minus(30, ChronoUnit.DAYS));
    ConversationId dashId = ConversationId.of("dash-1");
    Conversation dashboard = Conversation.startDashboard(
        dashId, BOT_ID, WhatsappJid.ofDashboard(BOT_ID.value()), NOW.minusSeconds(2_000_000));
    OwnerSentEmail sent = new OwnerSentEmail(
        "<msg-9>", BOT_ID, dashId, "prospect@x.com", "Propuesta", NOW.minusSeconds(3600));
    when(sentEmails.findUnrepliedByBotSince(eq(BOT_ID), any())).thenReturn(List.of(sent));
    when(mailReader.since(any(), any(), org.mockito.ArgumentMatchers.anyInt()))
        .thenReturn(new SinceResult(List.of(new ReplyHeader("uid:1", "<r-9>", "cliente@x.com",
            "Re: Propuesta", NOW, List.of("<msg-9>"))), "w2"));
    when(conversations.findByBotIdAndJid(BOT_ID, WhatsappJid.ofDashboard(BOT_ID.value())))
        .thenReturn(Optional.of(dashboard));
    when(sentEmails.findRepliedUnnotifiedByConversation(dashId)).thenReturn(List.of(sent));

    Result result = service.run();

    assertThat(result.alertsSent()).isEqualTo(1);
    assertThat(dashboard.messages()).singleElement()
        .satisfies(m -> assertThat(m.content()).contains("cliente@x.com"));
    org.mockito.Mockito.verifyNoInteractions(whatsapp, templates);
  }

  @Test
  void aReplyIsNeverAnnouncedToAnUnlinkedPhone() {
    Bot bot = bot("es");
    bot.unlinkAdminPhone(NOW);
    Integration integration = imapIntegration();
    primeBotWithIntegration(bot, integration, NOW.minus(30, ChronoUnit.DAYS));
    OwnerSentEmail sent = unrepliedEmail("<msg-1>", NOW.minusSeconds(3600));
    when(sentEmails.findUnrepliedByBotSince(eq(BOT_ID), any())).thenReturn(List.of(sent));
    when(mailReader.since(any(), any(), anyInt())).thenReturn(new SinceResult(List.of(
        new ReplyHeader("uid:1", "<reply-1>", "cliente@x.com", "Re: Propuesta", NOW,
            List.of("<msg-1>"))), "w2"));
    lenient().when(conversations.findByBotIdAndKind(BOT_ID, ConversationKind.OWNER_ADMIN))
        .thenReturn(Optional.of(ownerConversation(NOW.minusSeconds(60))));
    lenient().when(sentEmails.findRepliedUnnotifiedByConversation(ADMIN_CONV_ID))
        .thenReturn(List.of(sent));

    assertThat(service.run().alertsSent()).isZero();

    org.mockito.Mockito.verifyNoInteractions(whatsapp, templates);
  }

  @Test void emailReplyUsesManagerThreadAndAccountWindow() {
    Bot bot = Bot.create(BOT_ID, OWNER, "Ana", "p", NOW);
    var delivery = OwnerFixtures.manager(bot, conversations, bots, whatsapp, ids, clock, NOW);
    service = new DetectEmailRepliesService(sentEmails, bots, integrations, emailSender, mailReader,
        conversations, delivery, templates, ids, clock);
    Integration integration = imapIntegration();
    primeBotWithIntegration(bot, integration, NOW);
    OwnerSentEmail sent = unrepliedEmail("<msg-1>", NOW.minusSeconds(3600));
    when(sentEmails.findUnrepliedByBotSince(eq(BOT_ID), any())).thenReturn(List.of(sent));
    ReplyHeader reply = new ReplyHeader(
        "uid:1", "<reply-1>", "a@x.test", "Re: Propuesta", NOW, List.of("<msg-1>"));
    when(mailReader.since(eq(integration.imapCredentials().orElseThrow()), eq(null), eq(200)))
        .thenReturn(new SinceResult(List.of(reply), "next"));
    var thread = OwnerFixtures.managerThread(bot, ADMIN_CONV_ID, NOW);
    when(conversations.findByBotIdAndJid(BOT_ID, thread.jid())).thenReturn(Optional.of(thread));
    when(sentEmails.findRepliedUnnotifiedByConversation(ADMIN_CONV_ID)).thenReturn(List.of(sent));
    service.run();
    verify(whatsapp).sendText(eq("manager"), eq(OWNER_JID),
        org.mockito.ArgumentMatchers.startsWith("*Ana*\n"));
  }

  @Test void heldReplyIsRetriedAfterApprovalWithoutAnotherOpenEmail() {
    var sent = unrepliedEmail("last", NOW.minusSeconds(500));
    sent.markReplied("visitor@example.test", "subject", NOW);
    when(sentEmails.botIdsWithHeldReplies()).thenReturn(List.of(BOT_ID));
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot("es")));
    when(conversations.findByBotIdAndJid(BOT_ID, OWNER_JID))
        .thenReturn(Optional.of(ownerConversation(NOW.minusSeconds(90000))));
    when(sentEmails.findRepliedUnnotifiedByConversation(ADMIN_CONV_ID)).thenReturn(List.of(sent));
    when(templates.listTemplates(WABA_ID)).thenReturn(List.of()).thenReturn(List.of(
        new TemplateSummary("t", DetectEmailRepliesService.OWNER_REPLY_ALERT_TEMPLATE,
            "APPROVED", "UTILITY", "es", 0, 2, null, List.of(), -1, null, null, List.of(), null)));
    assertThat(service.run().alertsHeld()).isOne();
    assertThat(service.run().alertsSent()).isOne();
    verify(whatsapp).sendTemplate(eq(PHONE_NUMBER_ID), eq(OWNER_JID), any());
    org.mockito.Mockito.verifyNoInteractions(mailReader);
  }
}
