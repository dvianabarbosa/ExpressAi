package com.expressai.application.service;

import com.expressai.application.service.support.ManagerText;
import com.expressai.application.button.ButtonActionPayload;
import com.expressai.application.catalog.BotCatalogProducts;
import com.expressai.application.i18n.BatchOrderQuantities;
import com.expressai.application.i18n.BotMessages;
import com.expressai.application.i18n.MarketingOptOutKeywords;
import com.expressai.application.spend.AiSpendRefusedException;
import com.expressai.application.spend.SpendAttribution;
import com.expressai.application.spend.SpendCapNotice;
import com.expressai.application.spend.SpendGuard;
import com.expressai.domain.enums.AiProvider;
import com.expressai.domain.enums.ButtonActionType;
import com.expressai.application.plan.PlanResolver;
import com.expressai.application.policy.CreateEventGuardrail;
import com.expressai.application.policy.GuardrailResult;
import com.expressai.application.policy.SendEmailGuardrail;
import com.expressai.application.port.in.AiTurnRunner;
import com.expressai.application.port.in.OwnerTaskUseCase;
import com.expressai.application.port.in.WebChatRelayUseCase;
import com.expressai.application.port.in.OwnerTurnRunner;
import com.expressai.application.port.in.IngestIncomingWhatsappMessageUseCase;
import com.expressai.application.port.in.IngestIncomingWhatsappMessageUseCase.LocationPayload;
import com.expressai.application.port.in.IngestIncomingWhatsappMessageUseCase.MediaKind;
import com.expressai.application.port.in.IngestIncomingWhatsappMessageUseCase.MediaPayload;
import com.expressai.application.port.in.IngestIncomingWhatsappMessageUseCase.OrderItem;
import com.expressai.application.port.in.IngestIncomingWhatsappMessageUseCase.OrderPayload;
import com.expressai.application.port.in.CreateOrderCheckoutUseCase;
import com.expressai.application.port.in.DeliverOwnerConversationAlertsUseCase;
import com.expressai.application.port.in.AssistantProposalUseCase;
import com.expressai.application.port.in.MarkReferralOrderCompletedUseCase;
import com.expressai.application.port.in.QualifyReferralReminderUseCase;
import com.expressai.application.port.in.RecordOwnerConversationEventUseCase;
import com.expressai.application.port.in.RegisterDailyOrderPledgeUseCase;
import com.expressai.application.port.in.RequestHumanHandoffUseCase;
import com.expressai.application.port.in.ScheduleReminderUseCase;
import com.expressai.application.port.out.AiGateway;
import com.expressai.application.port.out.AiGateway.AiRequest;
import com.expressai.application.port.out.AiGateway.AiResult;
import com.expressai.application.port.out.AiGateway.InboundImage;
import com.expressai.application.port.out.AiGateway.KnowledgeDocument;
import com.expressai.application.port.out.AiGateway.SellableOption;
import com.expressai.application.port.out.AiGateway.ToolCall;
import com.expressai.application.port.out.AiGateway.ToolResult;
import com.expressai.application.service.support.BotKnowledgeLoader;
import com.expressai.application.service.support.BusinessProfilePrompt;
import com.expressai.application.service.support.CustomerMemoryTool;
import com.expressai.application.service.support.EmailReplyAlerts;
import com.expressai.application.service.support.LinkCodeAttempts;
import com.expressai.application.service.support.LinkTokens;
import com.expressai.application.service.support.PhoneNumbers;
import com.expressai.application.service.support.WebhookPayloads;
import com.expressai.application.service.support.MealPlanCalendar;
import com.expressai.application.service.support.MealPlanCalendarDelivery;
import com.expressai.application.port.out.BotAssetRepository;
import com.expressai.application.port.out.BotContactRepository;
import com.expressai.application.port.out.StripeConnectedAccountRepository;
import com.expressai.application.port.out.BotDocumentStorageGateway;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.CalendarGateway;
import com.expressai.application.port.out.CalendarGateway.CalendarEvent;
import com.expressai.application.port.out.CalendarGateway.NewEvent;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.ManagerLinks.Link;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.application.port.out.DailyManualOrderRepository;
import com.expressai.application.port.out.DailyOrderPledgeRepository;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.application.port.out.GoogleOAuthClient;
import com.expressai.application.port.out.IntegrationRepository;
import com.expressai.application.port.out.MailGateway;
import com.expressai.application.port.out.SmtpMailGateway;
import com.expressai.application.port.out.MetaCatalogGateway.CatalogProduct;
import com.expressai.application.port.out.AccountUsageRepository;
import com.expressai.application.port.out.AppointmentRepository;
import com.expressai.application.port.out.OneShotReminderRepository;
import com.expressai.application.port.out.OwnerSentEmailRepository;
import com.expressai.application.port.out.BotAdminLinkCodeRepository;
import com.expressai.application.parking.ParkingZoneMessages;
import com.expressai.application.parking.SpanishPlates;
import com.expressai.application.port.out.ParkingSessionRepository;
import com.expressai.application.port.out.ParkingZoneLookup;
import com.expressai.application.port.out.ParkingZoneLookup.ZoneMatch;
import com.expressai.application.port.out.PendingAiTurnRepository;
import com.expressai.application.port.out.AccountSecurityNotifier;
import com.expressai.application.port.out.UserRepository;
import com.expressai.application.service.support.OwnerProposalButtons;
import com.expressai.application.service.support.OwnerThreadDelivery;
import com.expressai.application.service.support.ProposalDecisions;
import com.expressai.application.port.out.ProcessedMessageStore;
import com.expressai.application.port.out.ReferralDiscountRepository;
import com.expressai.application.port.out.ReferralRepository;
import com.expressai.application.port.out.TranscriptionGateway;
import com.expressai.application.referral.ReferralCodeDetector;
import com.expressai.domain.entity.Referral;
import com.expressai.domain.entity.ReferralDiscount;
import com.expressai.domain.id.ReferralDiscountId;
import com.expressai.domain.id.ReferralId;
import com.expressai.application.port.out.WebhookEventPublisher;
import com.expressai.application.port.out.WhatsappGateway;
import com.expressai.application.port.out.WhatsappGateway.AudioMedia;
import com.expressai.application.port.out.WhatsappGateway.FlowMessage;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.BotAsset;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.entity.Integration;
import com.expressai.domain.entity.Appointment;
import com.expressai.domain.entity.OneShotReminder;
import com.expressai.domain.entity.OwnerSentEmail;
import com.expressai.domain.entity.AssistantProposal;
import com.expressai.domain.entity.StripeConnectedAccount;
import com.expressai.domain.entity.User;
import com.expressai.domain.enums.BotAssetType;
import com.expressai.domain.enums.IntegrationType;
import com.expressai.domain.enums.MessageMediaType;
import com.expressai.domain.enums.MessageOrigin;
import com.expressai.domain.enums.MessageRole;
import com.expressai.domain.enums.Plan;
import com.expressai.domain.enums.WebhookEventType;
import com.expressai.domain.id.BotAssetId;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.MessageId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.id.AppointmentId;
import com.expressai.domain.valuetype.DayHours;
import com.expressai.domain.valuetype.E164Phone;
import com.expressai.domain.valuetype.Email;
import com.expressai.domain.valuetype.MealPlannerSettings;
import com.expressai.domain.valuetype.SurveySettings;
import com.expressai.domain.valuetype.VacationWindow;
import com.expressai.domain.valuetype.WhatsappJid;
import java.text.Normalizer;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import com.expressai.application.whatsapp.CatalogOrderFlow;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import com.expressai.application.whatsapp.CatalogMenu;
import com.expressai.application.whatsapp.CatalogMenuResolver;
import com.expressai.application.whatsapp.SurveyCommandSettings;

@Service
public final class IngestIncomingWhatsappMessageService
    implements IngestIncomingWhatsappMessageUseCase, FoodOrderingToolkit, AiTurnRunner,
        CustomerTurnContext.Source {

  static final int HISTORY_LIMIT = 20;

  /** How many of the customer's most recent photos ride along in the prompt. Each costs roughly
   *  1–1.6k input tokens on the turn it arrives, then ~10% of that while it stays in the cached
   *  prefix — three covers "look at the photo I just sent" without an unbounded bill. */
  static final int IMAGE_ATTACHMENT_LIMIT = 3;

  /** Anthropic caps a single image at 5 MB and base64 inflates bytes by a third, so cap the raw
   *  payload below that. */
  private static final int MAX_IMAGE_BYTES = 3_500_000;

  private static final Set<String> SUPPORTED_IMAGE_MIME_TYPES =
      Set.of("image/jpeg", "image/png", "image/gif", "image/webp");

  private final OwnerThreadDelivery ownerDelivery;
  private OwnerFiles ownerFiles;

  @Autowired
  void setOwnerFiles(OwnerFiles files) {
    this.ownerFiles = files;
  }

  private final BotRepository bots;
  private final BotAssetRepository botAssets;
  private final BotDocumentStorageGateway botDocumentStorage;
  private final ConversationRepository conversations;
  private final IntegrationRepository integrations;
  private final ProcessedMessageStore processedMessages;
  private final WhatsappGateway whatsapp;
  private final TranscriptionGateway transcription;
  private final AiGateway ai;
  private final CalendarGateway calendar;
  private final MailGateway mail;
  private final SmtpMailGateway smtpMail;
  private final BotCatalogProducts catalogProducts;
  private final GoogleOAuthClient googleOAuthClient;
  private final SendEmailGuardrail sendEmailGuardrail;
  private final CreateEventGuardrail createEventGuardrail;
  private final CatalogMenuResolver catalogMenuResolver;
  private final CatalogOrderFlow catalogOrderFlow;
  private final StripeConnectedAccountRepository stripeAccounts;
  private final CreateOrderCheckoutUseCase createOrderCheckout;
  private final RegisterDailyOrderPledgeUseCase registerPledge;
  private final DailyOrderPledgeRepository pledges;
  private final DailyManualOrderRepository manualOrders;
  private final OneShotReminderRepository oneShotReminders;
  private final AppointmentRepository appointments;
  private final ReferralRepository referrals;
  private final ReferralDiscountRepository referralDiscounts;
  private final MarkReferralOrderCompletedUseCase markReferralOrderCompleted;
  private final QualifyReferralReminderUseCase qualifyReferralReminder;
  private final IdGenerator ids;
  private final Clock clock;
  private final ZoneId zone;
  private SpendGuard spendGuard = SpendGuard.OPEN;
  private final SurveyCommandSettings surveyCommand;
  private final PlanResolver plans;
  private final AccountUsageRepository accountUsage;
  private final ParkingZoneLookup parkingZones;
  private final ParkingSessionRepository parkingSessions;
  private final WebhookEventPublisher webhookEvents;
  private final String appBaseUrl;
  private final java.security.SecureRandom linkTokenRandom = new java.security.SecureRandom();
  private final LinkCodeAttempts linkCodeAttempts = new LinkCodeAttempts();
  private final PendingAiTurnRepository pendingTurns;
  private final Duration burstIdle;
  private final Duration burstMax;
  private final BotAdminLinkCodeRepository adminLinkCodes;
  private final OwnerTurnRunner ownerTurns;
  private final AssistantProposalUseCase proposals;
  private final ProposalDecisions decisions;
  private final OwnerProposalButtons proposalButtons;
  private final UserRepository users;
  private final AccountSecurityNotifier securityMail;
  private final OwnerSentEmailRepository ownerSentEmails;
  private final RecordOwnerConversationEventUseCase ownerAlerts;
  private final DeliverOwnerConversationAlertsUseCase ownerAlertDelivery;
  private final OwnerTaskUseCase ownerTasks;
  private final WebChatRelayUseCase webChat;
  private final BotContactRepository contacts;

  public IngestIncomingWhatsappMessageService(
      BotRepository bots,
      BotAssetRepository botAssets,
      BotDocumentStorageGateway botDocumentStorage,
      ConversationRepository conversations,
      IntegrationRepository integrations,
      ProcessedMessageStore processedMessages,
      WhatsappGateway whatsapp,
      TranscriptionGateway transcription,
      AiGateway ai,
      CalendarGateway calendar,
      MailGateway mail,
      SmtpMailGateway smtpMail,
      BotCatalogProducts catalogProducts,
      GoogleOAuthClient googleOAuthClient,
      SendEmailGuardrail sendEmailGuardrail,
      CreateEventGuardrail createEventGuardrail,
      CatalogMenuResolver catalogMenuResolver,
      CatalogOrderFlow catalogOrderFlow,
      StripeConnectedAccountRepository stripeAccounts,
      CreateOrderCheckoutUseCase createOrderCheckout,
      RegisterDailyOrderPledgeUseCase registerPledge,
      DailyOrderPledgeRepository pledges,
      DailyManualOrderRepository manualOrders,
      OneShotReminderRepository oneShotReminders,
      AppointmentRepository appointments,
      ReferralRepository referrals,
      ReferralDiscountRepository referralDiscounts,
      MarkReferralOrderCompletedUseCase markReferralOrderCompleted,
      QualifyReferralReminderUseCase qualifyReferralReminder,
      IdGenerator ids,
      Clock clock,
      ZoneId zone,
      SurveyCommandSettings surveyCommand,
      PlanResolver plans,
      AccountUsageRepository accountUsage,
      PendingAiTurnRepository pendingTurns,
      ParkingZoneLookup parkingZones,
      ParkingSessionRepository parkingSessions,
      WebhookEventPublisher webhookEvents,
      @Value("${expressai.app.base-url}") String appBaseUrl,
      @Value("${expressai.text.burst-idle-seconds:3}") long burstIdleSeconds,
      @Value("${expressai.text.burst-max-seconds:12}") long burstMaxSeconds,
      BotAdminLinkCodeRepository adminLinkCodes,
      OwnerTurnRunner ownerTurns,
      AssistantProposalUseCase proposals,
      ProposalDecisions decisions,
      OwnerProposalButtons proposalButtons,
      UserRepository users,
      AccountSecurityNotifier securityMail,
      OwnerSentEmailRepository ownerSentEmails,
      RecordOwnerConversationEventUseCase ownerAlerts,
      DeliverOwnerConversationAlertsUseCase ownerAlertDelivery,
      OwnerTaskUseCase ownerTasks,
      BotContactRepository contacts,
      WebChatRelayUseCase webChat, OwnerThreadDelivery ownerDelivery) {
    this.ownerDelivery = ownerDelivery;
    this.bots = Objects.requireNonNull(bots);
    this.botAssets = Objects.requireNonNull(botAssets);
    this.botDocumentStorage = Objects.requireNonNull(botDocumentStorage);
    this.conversations = Objects.requireNonNull(conversations);
    this.integrations = Objects.requireNonNull(integrations);
    this.processedMessages = Objects.requireNonNull(processedMessages);
    this.whatsapp = Objects.requireNonNull(whatsapp);
    this.transcription = Objects.requireNonNull(transcription);
    this.ai = Objects.requireNonNull(ai);
    this.calendar = Objects.requireNonNull(calendar);
    this.mail = Objects.requireNonNull(mail);
    this.smtpMail = Objects.requireNonNull(smtpMail);
    this.catalogProducts = Objects.requireNonNull(catalogProducts);
    this.googleOAuthClient = Objects.requireNonNull(googleOAuthClient);
    this.sendEmailGuardrail = Objects.requireNonNull(sendEmailGuardrail);
    this.createEventGuardrail = Objects.requireNonNull(createEventGuardrail);
    this.catalogMenuResolver = Objects.requireNonNull(catalogMenuResolver);
    this.catalogOrderFlow = Objects.requireNonNull(catalogOrderFlow);
    this.stripeAccounts = Objects.requireNonNull(stripeAccounts);
    this.createOrderCheckout = Objects.requireNonNull(createOrderCheckout);
    this.registerPledge = Objects.requireNonNull(registerPledge);
    this.pledges = Objects.requireNonNull(pledges);
    this.manualOrders = Objects.requireNonNull(manualOrders);
    this.oneShotReminders = Objects.requireNonNull(oneShotReminders);
    this.appointments = Objects.requireNonNull(appointments);
    this.referrals = Objects.requireNonNull(referrals);
    this.referralDiscounts = Objects.requireNonNull(referralDiscounts);
    this.markReferralOrderCompleted = Objects.requireNonNull(markReferralOrderCompleted);
    this.qualifyReferralReminder = Objects.requireNonNull(qualifyReferralReminder);
    this.ids = Objects.requireNonNull(ids);
    this.clock = Objects.requireNonNull(clock);
    this.zone = Objects.requireNonNull(zone);
    this.surveyCommand = Objects.requireNonNull(surveyCommand);
    this.plans = Objects.requireNonNull(plans);
    this.accountUsage = Objects.requireNonNull(accountUsage);
    this.parkingZones = Objects.requireNonNull(parkingZones);
    this.parkingSessions = Objects.requireNonNull(parkingSessions);
    this.webhookEvents = Objects.requireNonNull(webhookEvents);
    this.appBaseUrl = Objects.requireNonNull(appBaseUrl);
    this.pendingTurns = Objects.requireNonNull(pendingTurns);
    this.burstIdle = Duration.ofSeconds(burstIdleSeconds);
    this.burstMax = Duration.ofSeconds(burstMaxSeconds);
    this.adminLinkCodes = Objects.requireNonNull(adminLinkCodes);
    this.ownerTurns = Objects.requireNonNull(ownerTurns);
    this.proposals = Objects.requireNonNull(proposals);
    this.decisions = Objects.requireNonNull(decisions);
    this.proposalButtons = Objects.requireNonNull(proposalButtons);
    this.users = Objects.requireNonNull(users);
    this.securityMail = Objects.requireNonNull(securityMail);
    this.ownerSentEmails = Objects.requireNonNull(ownerSentEmails);
    this.ownerAlerts = Objects.requireNonNull(ownerAlerts);
    this.ownerAlertDelivery = Objects.requireNonNull(ownerAlertDelivery);
    this.ownerTasks = Objects.requireNonNull(ownerTasks);
    this.contacts = Objects.requireNonNull(contacts);
    this.webChat = Objects.requireNonNull(webChat);
  }

  /** Setter-injected so the many hand-built tests of this service keep the cap off. */
  @Autowired(required = false)
  public void setSpendGuard(SpendGuard spendGuard) {
    this.spendGuard = spendGuard == null ? SpendGuard.OPEN : spendGuard;
  }

  @Override
  public IngestResult ingest(IngestCommand command) {
    if (command.messageId() != null && !processedMessages.recordIfAbsent(command.messageId())) {
      return IngestResult.IGNORED_DUPLICATE;
    }

    Optional<Bot> botOpt = bots.findByWhatsappPhoneNumberId(command.phoneNumberId());
    if (botOpt.isEmpty()) {
      return IngestResult.IGNORED_NO_BOT;
    }
    Bot bot = botOpt.get();
    // Every paid call below (transcription, the inline AI fallback, the owner agent) is this
    // bot's spend.
    try (var spend = SpendAttribution.forBot(bot.id().value())) {
      return ingestFor(bot, command);
    }
  }

  private IngestResult ingestFor(Bot bot, IngestCommand command) {

    // Auto-learn the bot's own business number from the webhook metadata the first time we see it
    // (every inbound message carries display_phone_number). Powers wa.me share links with no manual
    // entry. No-op once known.
    if (command.businessDisplayPhone() != null
        && bot.ensureWhatsappNumber(command.businessDisplayPhone(), clock.now())) {
      bots.save(bot);
    }

    if (command.remoteJid().isGroup()) {
      return IngestResult.IGNORED_GROUP;
    }

    // Relay-only bots (spec 2026-10-18): the message.received webhook was already published by
    // the adapter; nothing here — AI, commands, buttons, catalog — may answer.
    if (bot.inboundRelayOnly() && !command.fromMe()) {
      return IngestResult.IGNORED_REPLY_MODE;
    }

    // Reserve the entire namespace, including malformed payloads. A label must never reach
    // marketing opt-out, reply-mode checks or the customer assistant.
    if (command.buttonReply() != null && command.buttonReply().payload().startsWith("OWNER_")) {
      String payload = command.buttonReply().payload();
      boolean approve = payload.startsWith(OwnerProposalButtons.APPROVE);
      String prefix = approve ? OwnerProposalButtons.APPROVE : OwnerProposalButtons.DECLINE;
      if (!command.fromMe() && isLiveAdminLine(bot, command.remoteJid())
          && payload.startsWith(prefix) && payload.length() > prefix.length()
          && proposals.settleWhatsapp(bot.id(), command.remoteJid(), payload.substring(prefix.length()),
              approve, bot.adminPhoneVerifiedAt().orElseThrow())) {
        return IngestResult.REPLIED;
      }
      System.getLogger(getClass().getName()).log(System.Logger.Level.INFO,
          "[proposals] dropped button bot=" + bot.id().value());
      return IngestResult.IGNORED_NO_CONTENT;
    }

    E164Phone sender = command.remoteJid().toE164();
    // The owner's own number must reach the handshake/admin branch even under WHITELIST/
    // SELF_ONLY (spec 2026-08-29-owner-admin-agent): the short-circuit means the owner lookup
    // only runs for messages the reply-mode gate would otherwise reject, so it's zero cost on
    // the normal (allowed) path.
    if (!bot.shouldReplyTo(command.fromMe(), sender)
        && !ownerBypassesReplyMode(bot, command, sender, clock.now())) {
      return IngestResult.IGNORED_REPLY_MODE;
    }

    if (command.media() != null && !command.fromMe() && isLiveAdminLine(bot, command.remoteJid())) {
      Instant at = clock.now();
      Conversation thread = resolveConversation(bot, command, at);
      claimAsOwnerThread(thread, at);
      conversations.save(thread);
      ownerFile(bot, thread, command.phoneNumberId(), bot.adminPhoneVerifiedAt().orElseThrow(),
          command.providerTime(), command.media());
      return IngestResult.REPLIED;
    }

    // Interactive Flow completion (e.g. the survey): WABA delivers the submitted answers as an
    // nfm_reply. Capture them (trace + email to the bot's notification address) regardless of any
    // operator takeover — it is data collection, not an automated conversational reply.
    if (command.flowResponse() != null && !command.flowResponse().isBlank()) {
      Instant now = clock.now();
      Conversation conversation = resolveConversation(bot, command, now);
      return handleSurveyResponse(bot, command, conversation, now);
    }

    if (command.catalogSelection() != null) {
      Instant now = clock.now();
      Conversation conversation = resolveConversation(bot, command, now);
      if (conversation.isBotPaused()) {
        String trace = "[Selección de catálogo] " + command.catalogSelection().displayTitle();
        conversation.appendUserMessage(MessageId.of(ids.newId()), trace, now);
        conversations.save(conversation);
        return IngestResult.IGNORED_BOT_PAUSED;
      }
      if (handleCatalogSelection(bot, command, conversation, now)) {
        return IngestResult.REPLIED;
      }
    }

    if (command.order() != null && command.order().hasItems()) {
      Instant now = clock.now();
      Conversation conversation = resolveConversation(bot, command, now);
      if (conversation.isBotPaused()) {
        Map<String, String> metaTitles = lookupCatalogTitles(bot, command.order());
        List<CatalogOrderFlow.CartItem> currentCart = catalogOrderFlow.currentCart(conversation);
        String orderUserMessage = formatOrderAsUserMessage(command.order(), currentCart, metaTitles);
        conversation.appendUserMessage(MessageId.of(ids.newId()), orderUserMessage, now);
        conversations.save(conversation);
        return IngestResult.IGNORED_BOT_PAUSED;
      }
      if (handleCatalogOrder(bot, command, conversation, now)) {
        return IngestResult.REPLIED;
      }
    }

    if (command.buttonReply() != null) {
      String btnPayload = command.buttonReply().payload();
      String btnText = command.buttonReply().text();

      // Parking duration pick (interactive-list row PARK:<minutes>:<tarifa>): answer with the
      // fee recap + payment link. Capability-gated like every parking path.
      if (bot.hasCapability(Bot.CAPABILITY_PARKING)) {
        Optional<ParkingZoneMessages.Selection> parkingPick =
            ParkingZoneMessages.decodeSelection(btnPayload);
        if (parkingPick.isPresent()) {
          return handleParkingSelection(bot, command, parkingPick.get(), btnText);
        }
      }

      // Registry: a bound button carries a self-describing payload (also decodes the legacy
      // PLEDGE_<n> / MARKETING_OPT_OUT forms). Dispatch by the binding first.
      Optional<ButtonActionPayload.ParsedAction> bound = ButtonActionPayload.decode(btnPayload);
      if (bound.isPresent()) {
        ButtonActionType type = bound.get().type();
        if (type == ButtonActionType.OPT_OUT) {
          return optOutFromButton(bot, command, btnText);
        }
        if (type == ButtonActionType.ASK_QUANTITY && bot.batchPreorderEnabled()) {
          return askPledgeQuantityFromButton(bot, command, btnText);
        }
        if (type == ButtonActionType.PLEDGE && bot.batchPreorderEnabled() && bound.get().param() != null) {
          return recordPledgeFromButton(bot, command, bound.get().param());
        }
      }

      // Fallback for buttons sent without an action payload (WhatsApp echoes the label back):
      // recognise the special ones by their label so un-bound templates keep working.
      if (MarketingOptOutKeywords.isUnsubscribeButtonLabel(btnText)
          || MarketingOptOutKeywords.classify(btnText) == MarketingOptOutKeywords.Intent.OPT_OUT) {
        return optOutFromButton(bot, command, btnText);
      }
      if (bot.batchPreorderEnabled() && BatchOrderQuantities.isOtherAmountButtonLabel(btnText)) {
        return askPledgeQuantityFromButton(bot, command, btnText);
      }
    }

    // Shared location (the built-in "Send your current location"): for parking-capable bots this
    // is a deterministic zone check, not an AI turn — the coordinates are matched against the
    // regulated-parking dataset and answered immediately. Bots without the capability fall
    // through and the turn ends as IGNORED_NO_CONTENT (a location carries no text).
    if (command.location() != null && bot.hasCapability(Bot.CAPABILITY_PARKING)) {
      return handleParkingLocation(bot, command, clock.now());
    }

    // A substantive message the platform cannot read (live location — delivered by Meta as type
    // 'unsupported' —, sticker, contact card, video…): never go silent. Record the attempt and
    // answer with a deterministic fallback that steers the customer to a channel that works.
    if (command.unsupportedType() != null) {
      Instant now = clock.now();
      Conversation conversation = resolveConversation(bot, command, now);
      conversation.appendUserMessage(
          MessageId.of(ids.newId()),
          "[Mensaje no compatible: " + command.unsupportedType() + "]", now);
      if (conversation.isBotPaused()) {
        conversations.save(conversation);
        return IngestResult.IGNORED_BOT_PAUSED;
      }
      String fallback = bot.hasCapability(Bot.CAPABILITY_PARKING)
          ? ParkingZoneMessages.unsupportedFallback()
          : BotMessages.unsupportedMessage(bot.language());
      return sendDeterministicText(bot, command, conversation, fallback, now);
    }

    // Inbound photo/document: archive the bytes and record the bubble first. Without a caption the
    // turn ends with a deterministic receipt (the AI cannot see the attachment); with a caption we
    // fall through so the caption rides the normal text pipeline (keywords, referral, AI reply)
    // with the media bubble already in history.
    //
    // mediaConversation is reused as-is (not re-queried) by the general flow below: the row
    // recordInboundMedia just saved isn't guaranteed visible to a fresh findByBotIdAndJid the
    // moment ingest stops being called from a non-transactional context (e.g. if it's ever wrapped
    // in @Transactional) — holding the instance sidesteps the read-after-write question entirely,
    // and saves a redundant load.
    Conversation mediaConversation = null;
    if (command.media() != null) {
      Instant mediaNow = clock.now();
      mediaConversation = resolveConversation(bot, command, mediaNow);
      MediaRecordOutcome mediaOutcome =
          recordInboundMedia(bot, command, mediaConversation, mediaNow);
      mediaConversation = mediaOutcome.conversation();
      if (mediaOutcome.result().isPresent()) {
        return mediaOutcome.result().get();
      }
    }

    // An uncaptioned photo appends no user message of its own — the media bubble IS the turn, so
    // it must stay in the history handed to the AI instead of being dropped as "the current turn".
    boolean mediaBubbleIsCurrentTurn =
        command.media() != null
            && command.media().kind() == MediaKind.IMAGE
            && !command.media().hasCaption();

    String text = resolveText(command, bot);
    // A voice note we could not turn into text (transcription failed, or the transcript came
    // back empty) must never vanish. The silent version of this path hid a three-week prod
    // outage (placeholder OPENAI_API_KEY, 2026-08-11..09-01): every voice note was dropped with
    // no reply, no dashboard record and no log.
    if (command.audio() != null && (text == null || text.isBlank())) {
      return handleUntranscribedVoiceNote(bot, command, clock.now());
    }
    if (text == null) {
      return IngestResult.IGNORED_TRANSCRIPTION_FAILED;
    }
    if (text.isBlank()) {
      return IngestResult.IGNORED_NO_CONTENT;
    }

    Instant now = clock.now();
    Conversation conversation = mediaConversation != null
        ? mediaConversation
        : resolveConversation(bot, command, now);

    if (command.contactName() != null) {
      // Display aid only: no-op when unchanged, so this never dirties the row on every message.
      conversation.updateContactName(command.contactName(), now);
    }

    // Owner admin agent (spec 2026-08-29): a verified owner talking to their own bot gets the
    // admin agent, never the customer paths below. Checked here — after text resolution so
    // voice notes work, before every customer branch so STOP/referral/menu can't swallow an
    // owner message. Payload-typed messages (buttons, orders, flows) above this point still
    // take their deterministic customer branches even from the owner: v1 scope is text.
    Optional<IngestResult> ownerOutcome =
        maybeHandleOwnerThread(bot, command, conversation, text, now);
    if (ownerOutcome.isPresent()) {
      return ownerOutcome.get();
    }

    // Marketing opt-out / opt-in keywords ("STOP" / "BAJA" / "START" / "ALTA"). Handled before the
    // paused check and every automated path so an unsubscribe request is always honoured, even
    // during an operator takeover.
    MarketingOptOutKeywords.Intent consent = MarketingOptOutKeywords.classify(text);
    if (consent == MarketingOptOutKeywords.Intent.OPT_OUT) {
      return applyMarketingConsent(bot, command, conversation, true, text, now);
    }
    if (consent == MarketingOptOutKeywords.Intent.OPT_IN && conversation.isMarketingOptedOut()) {
      return applyMarketingConsent(bot, command, conversation, false, text, now);
    }

    // Referral deep link ("...invitado por MARTA742"). Priority branch: handled before the menu,
    // checkout and LLM paths so an invited customer is always recognised and gets their discount.
    Optional<IngestResult> referralOutcome =
        handleReferralCode(bot, command, conversation, text, now);
    if (referralOutcome.isPresent()) {
      return referralOutcome.get();
    }

    // Operator has taken over this conversation. Persist the inbound message so the
    // dashboard reflects reality, but suppress every automated path (catalog menu,
    // checkout, AI reply, daily-limit notice) until the bot is explicitly resumed.
    if (conversation.isBotPaused()) {
      conversation.appendUserMessage(MessageId.of(ids.newId()), text, now);
      conversations.save(conversation);
      return IngestResult.IGNORED_BOT_PAUSED;
    }

    // Per-bot surveys (the Surveys automation): an owner-configured trigger sends that survey's
    // published flow. Checked before the platform-global legacy command so a bot's configuration
    // wins for its own number.
    if (bot.hasCapability(Bot.CAPABILITY_SURVEYS)) {
      Optional<SurveySettings> botSurvey = bot.surveyMatching(text);
      if (botSurvey.isPresent()) {
        SurveySettings s = botSurvey.get();
        return handleSurveyCommand(bot, command, conversation, text, now,
            s.flowId(), s.ctaText(), s.headerText(), s.bodyText(), s.flowScreen());
      }
    }

    // Survey command ("/encuesta"): reply with the interactive WhatsApp Flow instead of the LLM.
    // The flow is a multi-screen form the AI cannot render; answers come back later as an nfm_reply.
    if (surveyCommand.appliesTo(command.phoneNumberId()) && surveyCommand.matches(text)) {
      return handleSurveyCommand(bot, command, conversation, text, now,
          surveyCommand.flowId(), surveyCommand.ctaText(), surveyCommand.headerText(),
          surveyCommand.bodyText(), surveyCommand.screen());
    }

    // Parking street query: a typed address naming a regulated street gets the deterministic
    // zone answer (same automation as the shared-location check, minus the exact point). The
    // matcher is conservative — ambiguous names need a street prefix or parking intent — so
    // unrelated sentences still reach the AI. A matrícula in the text (checked second, so a
    // message naming both starts the new street flow) completes the pending session instead.
    if (bot.hasCapability(Bot.CAPABILITY_PARKING)) {
      Optional<ZoneMatch> streetMatch = parkingZones.matchStreetName(text);
      if (streetMatch.isPresent()) {
        return handleParkingStreetQuery(bot, command, conversation, text, streetMatch.get(), now);
      }
      Optional<String> plate = SpanishPlates.find(text);
      if (plate.isPresent()) {
        return handleParkingPlate(bot, command, conversation, text, plate.get(), now);
      }
    }

    // Batch pre-order: a bare quantity reply ("5", "5 raciones") records a pledge for that many
    // rations — the deterministic path for amounts beyond the fixed buttons (also after the "Other
    // amount" prompt). Free-text sentences ("quiero unas 5") fall through to the LLM's record_pledge.
    if (bot.batchPreorderEnabled()) {
      Integer freeTextQty = BatchOrderQuantities.parseQuantity(text);
      if (freeTextQty != null) {
        // Deterministic path — bypasses the LLM tool layer entirely, so handleRecordPledge's
        // vacation guard never runs here. The customer must be told, not silently dropped.
        if (bot.onVacationAt(now)) {
          conversation.appendUserMessage(MessageId.of(ids.newId()), text, now);
          return sendDeterministicText(
              bot, command, conversation, vacationCustomerReply(bot), now);
        }
        registerPledge.register(
            new RegisterDailyOrderPledgeUseCase.Command(bot, conversation, freeTextQty, now));
        return IngestResult.REPLIED;
      }
    }

    if (sendCatalogMenu(bot, command, text, conversation, now)) {
      return IngestResult.REPLIED;
    }

    if (handleCheckout(bot, command, text, conversation, now)) {
      return IngestResult.REPLIED;
    }

    Optional<Integer> dailyLimit = bot.dailyMessageLimit();
    if (dailyLimit.isPresent()) {
      Instant startOfDay = now.atZone(zone).toLocalDate().atStartOfDay(zone).toInstant();
      long todayCount = conversation.countUserMessagesSince(startOfDay);
      int limit = dailyLimit.get();
      if (todayCount >= limit) {
        // An uncaptioned photo's turn text is only the bubble's own placeholder — the bubble is
        // already the recorded user row, so don't append a duplicate "[Imagen]" row here.
        if (!mediaBubbleIsCurrentTurn) {
          conversation.appendUserMessage(MessageId.of(ids.newId()), text, now);
        }
        conversations.save(conversation);
        if (todayCount == limit) {
          String notice = BotMessages.dailyLimitReached(bot.language(), limit);
          String sentId = whatsapp.sendText(
              bot.whatsappPhoneNumberId().orElseThrow(), command.remoteJid(), notice);
          if (sentId != null) {
            processedMessages.recordIfAbsent(sentId);
          }
          return IngestResult.DAILY_LIMIT_NOTIFIED;
        }
        return IngestResult.DAILY_LIMIT_SILENT;
      }
    }

    // Account-wide monthly plan quota. Unlike the per-bot daily limit above, this spans every bot
    // the owner has and resets each calendar month (business zone). No subscription row means the
    // implicit FREE tier. We count this handled message, then — if the account was already at or
    // over its limit — store the inbound, notify once at the crossing, and skip the AI reply (the
    // cost driver), mirroring the daily-limit shape. Scope matches the daily limit: only the LLM
    // reply path is metered; the catalog/checkout/referral short-circuits above are not.
    Plan plan = plans.effectivePlan(bot.ownerId());
    if (!plan.unlimitedMessages()) {
      String period = java.time.YearMonth.from(now.atZone(zone)).toString();
      int monthlyUsed = accountUsage.currentUsage(bot.ownerId(), period);
      int monthlyLimit = plan.monthlyMessageLimit();
      accountUsage.increment(bot.ownerId(), period);
      if (monthlyUsed >= monthlyLimit) {
        // Same rationale as the daily-limit branch above: the media bubble already is the turn's
        // user row for an uncaptioned photo, so appending "[Imagen]" again would duplicate it.
        if (!mediaBubbleIsCurrentTurn) {
          conversation.appendUserMessage(MessageId.of(ids.newId()), text, now);
        }
        conversations.save(conversation);
        if (monthlyUsed == monthlyLimit) {
          String notice = BotMessages.monthlyLimitReached(bot.language(), monthlyLimit);
          String sentId = whatsapp.sendText(
              bot.whatsappPhoneNumberId().orElseThrow(), command.remoteJid(), notice);
          if (sentId != null) {
            processedMessages.recordIfAbsent(sentId);
          }
          return IngestResult.MONTHLY_LIMIT_NOTIFIED;
        }
        return IngestResult.MONTHLY_LIMIT_SILENT;
      }
    }

    if (!mediaBubbleIsCurrentTurn) {
      conversation.appendUserMessage(MessageId.of(ids.newId()), text, now);
    }
    // The bubble must be durable BEFORE the turn is handed off. Until this queue existed the row
    // was saved by runAiTurn on this same thread; now that thread returns first, so skipping this
    // save would lose the customer's message entirely — never stored, never answered.
    conversations.save(conversation);
    return deferOrRun(bot, conversation, text, now, mediaBubbleIsCurrentTurn);
  }

  /** Queues this conversation's AI turn for the end of its burst window.
   *
   *  <p>Fails OPEN: if the queue cannot be written the turn runs inline, exactly as it did before
   *  this queue existed. A duplicate reply is a far better failure than silence — the same
   *  principle the media claim was built on. */
  private IngestResult deferOrRun(
      Bot bot, Conversation conversation, String text, Instant now, boolean mediaIsCurrentTurn) {
    try {
      pendingTurns.enqueue(conversation.id(), bot.id(), now, burstIdle, burstMax);
      return IngestResult.DEFERRED_TO_BURST;
    } catch (RuntimeException ex) {
      // The manager claim rolls back together with its bubble and queue write.
      if (conversation.isManager()) throw ex;
      System.getLogger(getClass().getName())
          .log(System.Logger.Level.WARNING,
              "[burst] enqueue failed for conversation " + conversation.id().value()
                  + " \u2014 running the turn inline", ex);
      // consumedThrough is `now`: this path runs on the request thread, immediately after the
      // bubble it answers was appended at `now`, so `now` IS the newest message in the aggregate.
      return runAiTurn(
          bot, conversation, priorHistory(conversation, !mediaIsCurrentTurn), text, now, now);
    }
  }

  /** Whether the reply-mode gate (WHITELIST/SELF_ONLY) should be bypassed because the sender is
   *  THIS bot's admin — either already linked to this bot, or presenting a live link code minted
   *  for this bot right now. Mirrors the two checks in {@link #maybeHandleOwnerThread}, but must
   *  run BEFORE the gate (and thus before a conversation/text are even resolved), so it re-derives
   *  everything it needs from the raw command instead of reusing that method's state. */
  private boolean ownerBypassesReplyMode(
      Bot bot, IngestCommand command, E164Phone sender, Instant now) {
    String senderDigits = PhoneNumbers.digitsOnly(sender.value());
    if (senderDigits == null) {
      return false;
    }
    if (bot.hasVerifiedAdminPhone() && senderDigits.equals(bot.adminPhone().orElse(null))) {
      return true;
    }
    return command.text() != null && presentsLiveLinkCode(bot, senderDigits, command.text(), now);
  }

  /** Whether {@code text} is exactly THIS bot's live link code. A six-digit miss counts against
   *  the sender, and a sender over {@link LinkCodeAttempts}'s cap is never matched. A miss is
   *  counted at most once per message: the gate calls this only for messages it would reject,
   *  and a miss there drops the message before {@link #maybeHandleOwnerThread} runs. */
  private boolean presentsLiveLinkCode(Bot bot, String senderDigits, String text, Instant now) {
    String trimmed = text.trim();
    if (trimmed.length() != 6 || !trimmed.chars().allMatch(Character::isDigit)) {
      return false;
    }
    if (linkCodeAttempts.locked(bot.id(), senderDigits, now)) {
      return false;
    }
    if (adminLinkCodes.isActiveCode(bot.id(), trimmed, now)) {
      return true;
    }
    linkCodeAttempts.recordMiss(bot.id(), senderDigits, now);
    return false;
  }

  /** The admin-identity seam, per bot. Two checks, both against durable state and never against
   *  message content beyond an exact 6-digit code match: (1) a live link code minted for THIS
   *  bot stages the email confirmation; (2) a sender matching this bot's linked admin number
   *  routes to the admin agent through the normal burst queue. Anything else falls through
   *  untouched — including the same number texting a sibling bot it never linked. */
  private Optional<IngestResult> maybeHandleOwnerThread(
      Bot bot, IngestCommand command, Conversation conversation, String text, Instant now) {
    String senderDigits = PhoneNumbers.digitsOnly(command.remoteJid().toE164().value());
    if (senderDigits == null) {
      return Optional.empty();
    }

    boolean typed = command.text() != null && command.audio() == null && command.media() == null
        && command.buttonReply() == null && !command.fromMe();
    if (typed && presentsLiveLinkCode(bot, senderDigits, text, now)) {
      // A matched code does not link: it stages an email confirmation. Only the token from
      // that email (ConfirmOwnerLinkService) binds the number, so the thread is NOT claimed as
      // the admin line here — the sender is still unproven.
      conversation.appendUserMessage(MessageId.of(ids.newId()), text, now);
      return Optional.of(
          stageOwnerLinkConfirmation(bot, command, conversation, senderDigits, now));
    }

    if (bot.hasVerifiedAdminPhone() && senderDigits.equals(bot.adminPhone().orElse(null))) {
      flushOwner(bot, conversation, now);
      return Optional.of(ownerMessage(bot, command, conversation, text, typed, now,
          bot.adminPhoneVerifiedAt().orElseThrow()));
    }
    return Optional.empty();
  }

  void flushOwner(Bot bot, Conversation conversation, Instant now) {
    flushHeldEmailReplyAlerts(bot, conversation, now);
    ownerAlertDelivery.flush(bot, conversation, now);
    ownerTasks.flushHeldReports(bot, conversation, now);
    webChat.flushHeld(bot, conversation, now);
  }

  void managerQuestion(Bot bot, Conversation thread, String text, Instant now) {
    thread.appendUserMessage(MessageId.of(ids.newId()), text, now);
    conversations.saveOwnerPost(thread);
    deferOrRun(bot, thread, text, now, false);
  }

  void ownerFile(Bot bot, Conversation thread, String source, Instant verified, Instant sent,
      MediaPayload media) {
    var lines = ownerDelivery.lines();
    var live = lines.authority(bot, thread, clock.now());
    if (!live.getAsBoolean()) return;
    boolean stored = ownerFiles.receive(bot, thread, source, verified, sent, media);
    if (!live.getAsBoolean()) return;
    if (stored && media.hasCaption()) {
      lines.withBotLock(bot, () -> {
        if (live.getAsBoolean()) {
          var current = conversations.findById(thread.id()).filter(t -> t.isOwnerAdmin()
              && t.botId().equals(bot.id()) && t.jid().equals(thread.jid())).orElseThrow();
          Instant at = clock.now();
          current.appendUserMessage(MessageId.of(ids.newId()), media.caption(), at);
          conversations.saveOwnerPost(current);
          pendingTurns.enqueue(current.id(), bot.id(), at, burstIdle, burstMax);
        }
        return null;
      });
      return;
    }
    ownerDelivery.post(bot, thread, stored
        ? ManagerText.say(bot.language(), "Archivo disponible aquí durante una hora.",
            "File available here for one hour.", "Fitxer disponible ací durant una hora.")
        : ManagerText.say(bot.language(), "No se pudo guardar el archivo.",
            "Could not save the file.", "No s’ha pogut guardar el fitxer."), clock.now(), false);
  }

  Runnable prepareManagerVoice(Bot bot, Link link, IngestCommand command) {
    boolean capped = !spendGuard.canSpend(bot.id().value(), AiProvider.OPENAI);
    return () -> managerVoice(bot, link, command, capped);
  }

  /** Transcription can outlive a reset or an entire link. Only retain the identity across it. */
  private void managerVoice(Bot bot, Link link, IngestCommand command, boolean capped) {
    var lines = ownerDelivery.lines();
    String text = capped ? null : resolveText(command, bot);
    Runnable afterCommit = lines.withBotLock(bot, () -> {
      var thread = lines.open(bot, link).orElse(null);
      if (thread == null) return null;
      Instant at = clock.now();
      if (capped) {
        return () -> ownerDelivery.post(bot, thread, ManagerText.say(bot.language(),
            "Has agotado la asignación mensual de IA. Revisa tu plan en el panel.",
            "Your monthly AI allowance is used up. Check your plan in the dashboard.",
            "Has esgotat l’assignació mensual d’IA. Revisa el pla al tauler."), at, false);
      }
      return managerText(bot, link, thread, command, text, at, null);
    });
    if (afterCommit != null && lines.current(link)) afterCommit.run();
  }

  /** Called with the bot locked. Never deliver or run an admitted proposal here. */
  Runnable managerText(Bot bot, Link link,
      Conversation thread, IngestCommand command, String text, Instant at,
      java.util.function.Consumer<Runnable> defer) {
    if (text == null || text.isBlank()) {
      Runnable unreadable = () -> ownerDelivery.post(bot, thread, ManagerText.say(bot.language(),
          "No he podido leer el mensaje. Escríbelo, por favor.",
          "I couldn't read the message. Please type it.",
          "No he pogut llegir el missatge. Escriu-lo, per favor."), at, false);
      if (defer == null) return unreadable;
      defer.accept(unreadable);
      return null;
    }
    boolean voice = command.audio() != null;
    if (!voice && isResetCommand(text)) {
      String reply = resetReply(bot, thread, text, at);
      conversations.save(thread);
      return () -> ownerDelivery.post(bot, thread, reply, at, false);
    }
    if (!voice && text.startsWith("/clear ")) {
      return confirmClear(bot, thread, command, text, at);
    }
    if (isConfirmation(text) || "NO".equalsIgnoreCase(text.strip())) {
      var waiting = decisions.waiting(thread, at);
      if (!waiting.isEmpty()) {
        thread.appendUserMessage(MessageId.of(ids.newId()), text, at);
        conversations.saveOwnerPost(thread);
        if (voice) return () -> proposalButtons.remindAfterVoice(bot, thread);
        if (!canDecide(thread, command, waiting, at)) {
          defer.accept(() -> proposalButtons.show(bot, thread, waiting));
          return null;
        }
        return proposals.admitWhatsapp(bot.id(), thread.jid(), waiting.get(0).id(),
            isConfirmation(text), link.verifiedAt());
      }
    }
    managerQuestion(bot, thread, text, at);
    return null;
  }

  private Runnable confirmClear(Bot bot, Conversation thread, IngestCommand command,
      String text, Instant at) {
    var waiting = decisions.waiting(thread, at);
    boolean accepted = DashboardTools.confirmsClear(bot, thread, text, waiting, at)
        && canDecide(thread, command, waiting, at);
    thread.appendUserMessage(MessageId.of(ids.newId()), text, at,
        accepted ? MessageOrigin.DELETE_NAME : null);
    conversations.saveOwnerPost(thread);
    return () -> {
      ownerDelivery.post(bot, thread, DashboardTools.confirmationMessage(bot, accepted), at, false);
      proposalButtons.show(bot, thread, waiting);
    };
  }

  Runnable redisplay(Bot bot, Conversation thread, Instant at) {
    var waiting = decisions.waiting(thread, at);
    return () -> proposalButtons.show(bot, thread, waiting);
  }

  private boolean canDecide(Conversation conversation, IngestCommand command,
      List<AssistantProposal> waiting, Instant now) {
    return waiting.size() == 1 && proposalButtons.wasShown(waiting.get(0), conversation,
        command.providerTime())
        && waiting.get(0).createdAt().isAfter(now.minus(Duration.ofMinutes(10)));
  }

  /** Once a website forward has matched, even a failed relay must never execute as a command. */
  void managerForward(Bot bot, Conversation thread, String quote, String text, Instant now) {
    if (ownerDelivery.lines().manager(bot, thread).isEmpty()) return;
    if (!webChat.relayOwnerReply(bot, quote, text, now)) {
      throw new IllegalStateException("manager website reply failed");
    }
    thread.appendUserMessage(MessageId.of(ids.newId()), text, now, MessageOrigin.WEB_REPLY);
    conversations.saveOwnerPost(thread);
  }

  private IngestResult ownerMessage(Bot bot, IngestCommand command, Conversation conversation,
      String text, boolean typed, Instant now, Instant verifiedAt) {
    // A swipe-reply to a web chat forward is the owner answering a website visitor, not
    // talking to the agent (§4): record it on the thread — it keeps the 24h window honest —
    // relay it, and leave all proposals waiting. Other quotes flow on unchanged.
    if (command.quotedMessageId() != null
        && webChat.relayOwnerReply(bot, command.quotedMessageId(), text, now)) {
      claimAsOwnerThread(conversation, now);
      conversation.appendUserMessage(MessageId.of(ids.newId()), text, now, MessageOrigin.WEB_REPLY);
      conversations.save(conversation);
      return IngestResult.RELAYED_TO_WEB_CHAT;
    }
    if (typed && isResetCommand(text)) {
      return resetOwnerContext(bot, command, conversation, text, now);
    }
    if (typed && text.startsWith("/clear ")) {
      claimAsOwnerThread(conversation, now);
      confirmClear(bot, conversation, command, text, now).run();
      return IngestResult.REPLIED;
    }
    boolean yes = isConfirmation(text);
    if ((typed || command.audio() != null) && (yes || "NO".equalsIgnoreCase(text.trim()))) {
      List<AssistantProposal> waiting = decisions.waiting(conversation, now);
      if (!waiting.isEmpty()) {
        claimAsOwnerThread(conversation, now);
        conversation.appendUserMessage(MessageId.of(ids.newId()), text, now);
        if (!typed) {
          proposalButtons.remindAfterVoice(bot, conversation);
          return IngestResult.REPLIED;
        }
        conversations.save(conversation);
        if (canDecide(conversation, command, waiting, now)) {
          proposals.settleWhatsapp(bot.id(), command.remoteJid(), waiting.get(0).id(), yes, verifiedAt);
        } else {
          proposalButtons.show(bot, conversation, waiting);
        }
        return IngestResult.REPLIED;
      }
    }
    claimAsOwnerThread(conversation, now);
    conversation.appendUserMessage(MessageId.of(ids.newId()), text, now);
    conversations.save(conversation);
    return deferOrRun(bot, conversation, text, now, false);
  }

  /** Delivers every held email-reply alert for this owner conversation — oldest reply first, per
   *  {@link OwnerSentEmailRepository#findRepliedUnnotifiedByConversation} — before the owner's
   *  message is otherwise handled. Claims each row via {@link OwnerSentEmailRepository
   *  #tryMarkNotified} BEFORE sending, mirroring {@code DetectEmailRepliesService}'s
   *  claim-before-send rule: once that call returns {@code true} the row is consumed here and
   *  must never be retried, even if persisting the message or the WhatsApp send itself blows up.
   *  {@code DetectEmailRepliesService}'s poll tick reads the same
   *  {@code findRepliedUnnotifiedByConversation} queue independently, so both can observe the same
   *  unnotified row before either writes back — a {@code false} return means the other caller won
   *  the claim and is delivering it, so this row is silently skipped, not retried or logged as a
   *  failure. Each row is isolated in its own try/catch so one bad row (e.g. a stale phone number
   *  id) never swallows the rest of the queue. */
  private void flushHeldEmailReplyAlerts(Bot bot, Conversation conversation, Instant now) {
    var sources = ownerDelivery.lines().notificationSources(bot, conversation);
    for (OwnerSentEmail held : sources.stream()
        .flatMap(c -> ownerSentEmails.findRepliedUnnotifiedByConversation(c.id()).stream()).toList()) {
      try {
        if (!ownerSentEmails.tryMarkNotified(held.messageId(), now)) {
          continue; // DetectEmailRepliesService's tick already claimed and is delivering this row
        }
        String alert = EmailReplyAlerts.alertText(bot, held, conversation.isManager());
        com.expressai.domain.entity.Message persisted =
            conversation.appendAssistantMessage(MessageId.of(ids.newId()), alert, now, MessageOrigin.PROACTIVE);
        conversations.saveOwnerPost(conversation);
        String wamid =
            ownerDelivery.send(bot, conversation, alert);
        if (wamid != null) {
          conversations.attachWabaMessageId(persisted.id(), wamid);
        }
      } catch (RuntimeException ex) {
        System.getLogger(getClass().getName())
            .log(System.Logger.Level.WARNING, "[email-replies] held-alert flush failed", ex);
      }
    }
  }

  /** Checkpoint both command and confirmation at the reset instant. */
  private IngestResult resetOwnerContext(
      Bot bot, IngestCommand command, Conversation conversation, String text, Instant now) {
    return sendDeterministicText(bot, command, conversation, resetReply(bot, conversation, text, now), now);
  }

  private String resetReply(Bot bot, Conversation conversation, String text, Instant now) {
    claimAsOwnerThread(conversation, now);
    int declined = decisions.declineWhatsapp(bot, conversation, now);
    String prefix = declined == 0 ? "" : botSpeaksEnglish(bot)
        ? "Pending proposals declined: " + declined + ".\n\n"
        : "Propuestas pendientes rechazadas: " + declined + ".\n\n";
    conversation.appendUserMessage(MessageId.of(ids.newId()), text, now);
    conversation.resetAiContext(now);
    String reply = botSpeaksEnglish(bot)
        ? "🧹 Memory cleared — I'm starting from scratch. Earlier messages stay in this chat, "
            + "I just no longer take them into account."
        : "🧹 Memoria borrada — empiezo de cero. Los mensajes anteriores siguen en este chat, "
            + "solo dejo de tenerlos en cuenta.";
    if (conversation.isManager() && "va".equalsIgnoreCase(bot.language())) {
      prefix = declined == 0 ? "" : "Propostes rebutjades: " + declined + ".\n\n";
      reply = "🧹 Memòria esborrada. Comence de zero.";
    }
    return prefix + reply;
  }

  private static boolean isResetCommand(String text) {
    return text.trim().equalsIgnoreCase("/reset");
  }

  /** True when a manager message can only be stored and queued. Voice needs a transcription, a
   *  YES or NO can run an approved action, and a reset answers at once. An empty text answers too. */
  static boolean onlyQueues(String text, AudioPayload voice) {
    return voice == null && text != null && !text.isBlank() && !isResetCommand(text)
        && !text.startsWith("/clear ") && !isConfirmation(text) && !"NO".equalsIgnoreCase(text.trim());
  }

  private static boolean isConfirmation(String text) {
    String t = text.trim().toUpperCase(java.util.Locale.ROOT);
    return t.equals("YES") || t.equals("SI") || t.equals("SÍ");
  }

  /** Flags the thread as the owner's admin line and clears any stale operator pause. The pause
   *  exists so the bot never speaks over a human handling a customer — meaningless here, where
   *  the human IS the sender. Left set, it silences the agent forever: the burst worker skips
   *  paused threads silently, and the owner thread is hidden from the panel so nobody could
   *  unpause it (prod incident 2026-08-29 — the number's old customer-era thread carried a pause
   *  from a manual dashboard reply). */
  private static void claimAsOwnerThread(Conversation conversation, Instant now) {
    conversation.markOwnerAdmin();
    if (conversation.isBotPaused()) {
      conversation.resumeBot(now);
    }
  }

  /** Spec 2026-08-29-owner-admin-agent-design.md §1 (per-bot since V100): the router trusts
   *  only the LIVE {@code bots.admin_phone} value, never the conversation's sticky
   *  {@code OWNER_ADMIN} flag alone. Re-checked on every turn so an owner who unlinks a bot
   *  immediately loses admin delegation there, even though the flag itself stays set (the
   *  thread must stay excluded from customer sends/metrics regardless). Returns the link's
   *  verification instant — the admin agent's history starts there. */
  private Optional<Instant> adminLinkVerifiedAtFor(Bot bot, Conversation conversation) {
    if (conversation.isManager()) {
      return ownerDelivery.lines().manager(bot, conversation).map(link -> link.verifiedAt());
    }
    if (!bot.hasVerifiedAdminPhone()) {
      return Optional.empty();
    }
    String senderDigits = PhoneNumbers.digitsOnly(conversation.jid().toE164().value());
    if (senderDigits == null || !senderDigits.equals(bot.adminPhone().orElse(null))) {
      return Optional.empty();
    }
    return bot.adminPhoneVerifiedAt();
  }

  /** How long the emailed confirmation link stays valid. */
  static final Duration LINK_CONFIRM_TTL = Duration.ofMinutes(15);

  /** Only the login mailbox receives the token. Never use an editable bot mailbox here. */
  private IngestResult stageOwnerLinkConfirmation(
      Bot bot, IngestCommand command, Conversation conversation, String senderDigits,
      Instant now) {
    if (bot.whatsappNumber().map(PhoneNumbers::digitsOnly).filter(senderDigits::equals).isPresent()) {
      return sendDeterministicText(bot, command, conversation, botSpeaksEnglish(bot)
          ? "Send the code from a different number than the assistant's."
          : "Envía el código desde un número distinto al del asistente.", now);
    }
    Optional<Email> login = users.findById(bot.ownerId()).map(User::email);
    if (login.isEmpty() || !securityMail.available()) {
      return sendDeterministicText(bot, command, conversation, ownerLinkEmailFailed(bot), now);
    }
    byte[] raw = new byte[32];
    linkTokenRandom.nextBytes(raw);
    String token = java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(raw);
    adminLinkCodes.putPending(
        bot.id(), senderDigits, LinkTokens.sha256Hex(token), now.plus(LINK_CONFIRM_TTL));
    try {
      securityMail.send(login.get().value(),
          ownerLinkEmailSubject(bot), ownerLinkEmailBody(bot, senderDigits, token));
    } catch (RuntimeException ex) {
      // Keep the code usable and tell the sender to retry.
      return sendDeterministicText(bot, command, conversation, ownerLinkEmailFailed(bot), now);
    }
    // Only now: a failed send above keeps the code alive, because that reply says "text the
    // code again".
    adminLinkCodes.consumeCode(bot.id(), now);
    return sendDeterministicText(
        bot, command, conversation, ownerLinkCheckYourEmail(bot), now);
  }

  private static boolean botSpeaksEnglish(Bot bot) {
    return bot.language() != null
        && bot.language().toLowerCase(java.util.Locale.ROOT).startsWith("en");
  }

  private static String ownerLinkEmailFailed(Bot bot) {
    return botSpeaksEnglish(bot)
        ? "I couldn't send the confirmation email. Text the code again or contact support."
        : "No hemos podido enviar el email de confirmación. Vuelve a enviar el código o contacta con soporte.";
  }

  private static String ownerLinkCheckYourEmail(Bot bot) {
    return botSpeaksEnglish(bot)
        ? "Open the link sent to your login email within 15 minutes to activate admin access."
        : "Abre el enlace enviado a tu email de inicio de sesión antes de 15 minutos para activar el acceso admin.";
  }

  private String ownerLinkEmailSubject(Bot bot) {
    if (botSpeaksEnglish(bot)) {
      return "Confirm WhatsApp admin access for " + bot.name();
    }
    return "Confirma el acceso admin por WhatsApp de " + bot.name();
  }

  private String ownerLinkEmailBody(Bot bot, String senderDigits, String token) {
    String masked = maskDigits(senderDigits);
    String url = appBaseUrl + "/link-confirm?token=" + token;
    if (botSpeaksEnglish(bot)) {
      return "The WhatsApp number " + masked + " just used your admin code with " + bot.name()
          + ".\n\nIf that was you, confirm here (valid for 15 minutes):\n" + url
          + "\n\nIf it wasn't you, ignore this email — nothing is linked without this"
          + " confirmation.";
    }
    return "El número de WhatsApp " + masked + " acaba de usar tu código de administración con "
        + bot.name() + ".\n\nSi has sido tú, confírmalo aquí (válido durante 15 minutos):\n" + url
        + "\n\nSi no has sido tú, ignora este email — sin esta confirmación no se vincula nada.";
  }

  private static String maskDigits(String digits) {
    int keep = Math.min(3, digits.length());
    return "•".repeat(digits.length() - keep) + digits.substring(digits.length() - keep);
  }

  /** Runs one AI turn for a conversation: assembles the prompt from history, calls the model,
   *  dispatches any tool calls, persists the reply and sends it.
   *
   *  <p>Deliberately depends on nothing but the aggregate. Inbound image bytes are re-read from
   *  S3 by storage key inside {@code loadInboundImages}, and the recipient comes from
   *  {@code conversation.jid()} — so this can run long after the webhook request that triggered
   *  it has returned, on a worker thread, which is exactly what the burst queue does with it. */
  @Override
  public IngestResult runAiTurn(
      Bot bot,
      Conversation conversation,
      List<com.expressai.domain.entity.Message> historyForAi,
      String text,
      Instant now,
      Instant consumedThrough) {
    // Owner threads run the admin agent. The branch lives here — not in the burst worker — so
    // both the queue path and deferOrRun's inline fallback route identically. Per spec
    // 2026-08-29-owner-admin-agent-design.md §1 (per-bot since V100), "the router trusts only
    // the live bots.admin_phone value — a stale flag alone grants nothing": isOwnerAdmin() is
    // sticky (kept on the conversation so the thread stays excluded from sends/metrics even
    // after unlink), so delegating also requires this bot's admin phone to verify live, right
    // now. Otherwise fall through to the normal customer turn — a revoked number must not
    // inherit admin access from a flag that never gets cleared.
    // The dashboard owner thread is the owner by construction (only an authenticated request for
    // an owned bot can write to it), and must never fall through to a customer turn.
    if (conversation.channel() == com.expressai.domain.enums.ConversationChannel.DASHBOARD) {
      ownerTurns.runOwnerTurn(bot, conversation, historyForAi, text, now, consumedThrough);
      return IngestResult.REPLIED;
    }
    if (conversation.isManager() && !conversation.isOwnerAdmin()) return IngestResult.IGNORED_NO_BOT;
    if (conversation.isOwnerAdmin()) {
      Optional<Instant> verifiedAt = adminLinkVerifiedAtFor(bot, conversation);
      if (conversation.isManager()
          && (verifiedAt.isEmpty() || consumedThrough.isBefore(verifiedAt.get()))) {
        return IngestResult.IGNORED_NO_BOT;
      }
      if (verifiedAt.isPresent()) {
        // The admin thread is the number's OLD thread with the bot — months of customer-era
        // exchanges where the assistant was the customer persona. Feeding that mixed-persona
        // history to the admin agent makes it hallucinate, so its context starts at the moment
        // the phone was verified (re-linking resets it again).
        Instant linkedAt = verifiedAt.get();
        List<com.expressai.domain.entity.Message> ownerHistory = historyForAi.stream()
            .filter(m -> !m.createdAt().isBefore(linkedAt))
            .toList();
        ownerTurns.runOwnerTurn(bot, conversation, ownerHistory, text, now, consumedThrough);
        return IngestResult.REPLIED;
      }
    }

    // Over the monthly AI spend cap (spec 2026-10-06-spend-cap): the customer's bubble is already
    // stored for the owner to answer by hand; the customer is told once a month, then silence.
    if (!spendGuard.canSpend(bot.id().value(), AiProvider.ANTHROPIC)) {
      return answerSpendCapped(bot, conversation, consumedThrough);
    }

    Instant replyAt = replyStampFor(consumedThrough);
    CustomerTurnContext business = customerTurnContext(bot, now);
    Optional<Integration> calendarIntegration = business.calendarIntegration();
    Optional<Integration> emailIntegration = business.emailIntegration();
    Optional<ReferralDiscount> pendingDiscount =
        referralDiscounts.findPendingByConversationId(conversation.id());
    boolean referralOrderPending = pendingDiscount.isPresent();
    // Fold the referral-discount directive into menuContext (the AI adapter concatenates all
    // context blocks anyway) so the quote guidance reaches the prompt as plain text.
    String menuContext =
        joinNonBlank(business.menuContext(),
            referralDiscountDirective(bot, pendingDiscount),
            bot.hasCapability(Bot.CAPABILITY_FOOD_ORDERING)
                ? buildPurchaseHistoryContext(conversation, bot.language()) : null,
            business.referralPromoContext());

    // Per-customer plan state (saved preferences, or a previous opt-out the model must respect).
    // Rides in the dynamic (uncached) context; the per-bot planner instructions are stable.
    String mealPlannerContext = business.mealPlannerEnabled()
        ? conversation.mealPlanner().map(MealPlannerSettings::promptSummary).orElse(null)
        : null;

    AiRequest request = business.request(
        historyForAi,
        text,
        menuContext,
        referralOrderPending,
        mealPlannerContext,
        loadInboundImages(historyForAi),
        conversation.customerMemoryPromptSection());
    // Read once, consumed after the reply is recorded: a note left while the model is thinking
    // carries a newer timestamp and survives for the next turn.
    Instant noteAt = conversation.supervisorNoteAt().orElse(null);
    request = request.withSupervisorNoteContext(conversation.supervisorNotePromptSection(now));

    AiResult initial;
    try {
      initial = ai.processMessage(request);
    } catch (AiSpendRefusedException ex) {
      // The allowance ran out between the check above and the call: same notice as the up-front
      // check (spec ai-allowance).
      return answerSpendCapped(bot, conversation, consumedThrough);
    }
    String reply = initial.reply();

    if (initial.toolCalls() != null && !initial.toolCalls().isEmpty()) {
      List<ToolResult> toolResults = dispatchToolCalls(
          bot, conversation, calendarIntegration, emailIntegration, initial.toolCalls());
      // The follow-up turn replays the same AiRequest, so it reuses the cached system/tools/
      // history prefix and keeps the time-context, order-cutoff and batch pre-order rules the
      // initial turn already carried — no separate context plumbing needed. The CUSTOMER MEMORY
      // block IS refreshed here, though: a fact the tools just saved (e.g. remember_customer_fact)
      // must be visible to the model that words the reply, or the same turn tells the customer
      // both "saved" and "I know nothing about you". Only that uncached trailing block changes.
      try {
        reply = ai.processWithToolResults(
            request.withCustomerMemoryContext(conversation.customerMemoryPromptSection()),
            toolResults);
      } catch (AiSpendRefusedException ex) {
        // The tools already ran (a checkout link may exist): salvage a reply from their results
        // rather than dropping them, as for an empty summary.
        reply = null;
      }
      if (reply == null || reply.isBlank()) {
        reply = fallbackToolReply(toolResults, bot.language());
      }
      if (toolResults.stream().noneMatch(
          result -> "send_email".equals(result.name())
              && result.result() != null
              && result.result().contains("Email sent successfully"))) {
        maybeSendOrderConfirmationEmail(bot, emailIntegration, conversation, text, reply);
      }
    } else {
      maybeSendOrderConfirmationEmail(bot, emailIntegration, conversation, text, reply);
    }

    // NOT clock.now(). The four other appendAssistantMessage call sites in this class stamp the
    // `now` they were handed, which for them is the same request that appended the user bubble.
    // This one used to read the clock instead — and it is the one call that can return minutes
    // after its history was loaded, so the clock is exactly the wrong source. See replyStampFor.
    com.expressai.domain.entity.Message assistantReply =
        conversation.appendAssistantMessage(MessageId.of(ids.newId()), reply, replyAt);
    conversations.save(conversation);
    if (request.supervisorNoteContext() != null) {
      conversations.clearSupervisorNote(conversation.id(), noteAt);
    }

    String sentId = whatsapp.sendText(
        bot.whatsappPhoneNumberId().orElseThrow(), conversation.jid(), reply);
    if (sentId != null) {
      conversations.attachWabaMessageId(assistantReply.id(), sentId);
      processedMessages.recordIfAbsent(sentId);
    }

    // Owner conversation alerts (spec 2026-09-01): after the customer has been answered, never
    // before. The use case swallows its own failures; a dead events table must not cost a reply.
    ownerAlerts.recordVisit(bot, conversation, consumedThrough, text, now);

    // The reply just went out carrying the announce directive, so the customer has now been told
    // about their pending discount — never announce it as news again.
    pendingDiscount
        .filter(d -> d.customerNotifiedAt().isEmpty())
        .ifPresent(d -> {
          d.markCustomerNotified(clock.now());
          referralDiscounts.save(d);
        });
    return IngestResult.REPLIED;
  }

  /** The per-business half of a customer turn (see {@link CustomerTurnContext}): shared by
   *  {@link #runAiTurn} and the dashboard test chat so both see the same business. */
  @Override
  public CustomerTurnContext customerTurnContext(Bot bot, Instant now) {
    List<Integration> botIntegrations = integrations.findByBotId(bot.id());
    Optional<Integration> calendarIntegration =
        enabled(botIntegrations, IntegrationType.GOOGLE_CALENDAR);
    // Email send transport: prefer Gmail (OAuth) but fall back to a generic SMTP account.
    Optional<Integration> emailIntegration = emailIntegration(botIntegrations);

    List<KnowledgeDocument> knowledgeDocs = loadKnowledgeDocs(bot);
    boolean stripeReady = isStripeReady(bot);
    List<SellableOption> sellableOptions = stripeReady ? loadSellableOptions(bot) : List.of();

    boolean appointmentsEnabled =
        bot.appointmentRemindersEnabled() && bot.hasCapability(Bot.CAPABILITY_APPOINTMENTS);
    String timeContext =
        (bot.dailyReminderEnabled() || bot.batchPreorderEnabled() || bot.operatingHoursEnabled()
            || appointmentsEnabled || bot.vacationEnabled())
            ? buildBotTimeContext(bot, now, bot.language()) : null;
    return new CustomerTurnContext(
        bot.personality(),
        bot.knowledgeHostnames(),
        knowledgeDocs,
        calendarIntegration,
        emailIntegration,
        bot.notificationEmail().map(Email::value).orElse(null),
        sellableOptions,
        bot.dailyReminderEnabled(),
        timeContext,
        buildOrderCutoffContext(bot, now, bot.language()),
        buildBatchPreorderContext(bot, now, bot.language()),
        buildMenuContext(bot, now, bot.language()),
        buildReferralPromoContext(bot),
        bot.referralCampaign().enabled(),
        bot.batchPrepayEnabled(),
        appointmentsEnabled,
        bot.hasCapability(Bot.CAPABILITY_MEAL_PLANNER),
        BusinessProfilePrompt.render(bot));
  }

  /** The ration count a batch pre-order button encodes, or null when this isn't a recognised pledge
   *  tap. Pledge buttons carry a static payload of the form {@code PLEDGE_<n>} (n ≥ 1), set at
   *  template-approval time. Returns null when the bot hasn't enabled batch pre-orders so other
   *  quick-reply buttons fall through to normal text handling. */
  /** Opt-out (unsubscribe) from a button tap. */
  private IngestResult optOutFromButton(Bot bot, IngestCommand command, String btnText) {
    Instant now = clock.now();
    Conversation conversation = resolveConversation(bot, command, now);
    String inbound = (btnText == null || btnText.isBlank()) ? "[Unsubscribe]" : btnText;
    return applyMarketingConsent(bot, command, conversation, true, inbound, now);
  }

  /** "Other amount" / ask-quantity from a button tap: record the tap and prompt for a number. */
  private IngestResult askPledgeQuantityFromButton(Bot bot, IngestCommand command, String btnText) {
    Instant now = clock.now();
    Conversation conversation = resolveConversation(bot, command, now);
    String inbound = (btnText == null || btnText.isBlank()) ? "[Otra cantidad]" : btnText;
    conversation.appendUserMessage(MessageId.of(ids.newId()), inbound, now);
    conversations.save(conversation);
    if (conversation.isBotPaused()) {
      return IngestResult.IGNORED_BOT_PAUSED;
    }
    String prompt = BotMessages.askPledgeQuantity(bot.language());
    String sentId = whatsapp.sendText(
        bot.whatsappPhoneNumberId().orElseThrow(), command.remoteJid(), prompt);
    if (sentId != null) {
      processedMessages.recordIfAbsent(sentId);
    }
    return IngestResult.REPLIED;
  }

  /** Record a fixed-quantity pledge from a button tap. */
  private IngestResult recordPledgeFromButton(Bot bot, IngestCommand command, int qty) {
    Instant now = clock.now();
    Conversation conversation = resolveConversation(bot, command, now);
    if (conversation.isBotPaused()) {
      conversation.appendUserMessage(MessageId.of(ids.newId()), "[Pre-pedido] " + qty, now);
      conversations.save(conversation);
      return IngestResult.IGNORED_BOT_PAUSED;
    }
    // Deterministic path — bypasses the LLM tool layer entirely, so handleRecordPledge's vacation
    // guard never runs here. The customer must be told, not silently dropped.
    if (bot.onVacationAt(now)) {
      conversation.appendUserMessage(MessageId.of(ids.newId()), "[Pre-pedido] " + qty, now);
      return sendDeterministicText(bot, command, conversation, vacationCustomerReply(bot), now);
    }
    registerPledge.register(
        new RegisterDailyOrderPledgeUseCase.Command(bot, conversation, qty, now));
    return IngestResult.REPLIED;
  }

  /** Outcome of {@link #recordInboundMedia}: the conversation the rest of the turn must keep
   *  using — normally the same instance passed in, but re-read after a won media-burst claim —
   *  paired with the turn's result, or an empty result when a caption is present and the normal
   *  text pipeline should continue with it. */
  private record MediaRecordOutcome(Conversation conversation, Optional<IngestResult> result) {}

  /** Persists an inbound media message (photo/document). Returns the turn's result, or empty when
   *  a caption is present and the normal text pipeline should continue with it. */
  private MediaRecordOutcome recordInboundMedia(
      Bot bot, IngestCommand command, Conversation conversation, Instant now) {
    MediaPayload media = command.media();
    String mimetype = media.mimetype();
    String storageKey = null;
    try {
      WhatsappGateway.MediaDownload download = whatsapp.fetchMedia(
          bot.whatsappPhoneNumberId().orElseThrow(), media.mediaId());
      if (download.mimetype() != null && !download.mimetype().isBlank()) {
        mimetype = download.mimetype();
      }
      if (download.bytes() != null && download.bytes().length > 0) {
        BotDocumentStorageGateway.StoredDocument stored = botDocumentStorage.upload(
            new BotDocumentStorageGateway.StoredDocumentRequest(
                download.bytes(),
                (mimetype == null || mimetype.isBlank()) ? "application/octet-stream" : mimetype,
                bot.id().value() + "/chat-media",
                mediaObjectFilename(media, mimetype)));
        storageKey = stored.key();
      }
    } catch (RuntimeException ex) {
      // Archiving must never lose the event — the bubble still renders, just without a preview.
    }

    MessageMediaType mediaType =
        media.kind() == MediaKind.IMAGE ? MessageMediaType.IMAGE : MessageMediaType.DOCUMENT;
    String filename = media.filename().isBlank() ? null : media.filename();
    conversation.appendUserMediaMessage(
        MessageId.of(ids.newId()), inboundMediaPlaceholder(media, bot.language()), now,
        mediaType, mimetype, filename, storageKey);
    conversations.save(conversation);

    if (conversation.isBotPaused()) {
      return new MediaRecordOutcome(conversation, Optional.of(IngestResult.IGNORED_BOT_PAUSED));
    }
    if (media.hasCaption()) {
      return new MediaRecordOutcome(conversation, Optional.empty());
    }
    if (media.kind() == MediaKind.IMAGE) {
      // No caption: the photo itself IS the message. The burst queue merges it with any sibling
      // photos and with a follow-up question, so there is nothing to claim and no re-read to do —
      // the worker loads the conversation after the window closes and sees the whole burst.
      return new MediaRecordOutcome(conversation, Optional.empty());
    }

    String ack = BotMessages.mediaReceived(bot.language());
    // `now`, not clock.now(): the bubble this acknowledges was appended at `now` a few lines up,
    // and an ack that read the clock afresh would drift ahead of it for no reason.
    com.expressai.domain.entity.Message ackMsg =
        conversation.appendAssistantMessage(MessageId.of(ids.newId()), ack, now);
    conversations.save(conversation);
    String sentId = whatsapp.sendText(
        bot.whatsappPhoneNumberId().orElseThrow(), command.remoteJid(), ack);
    if (sentId != null) {
      conversations.attachWabaMessageId(ackMsg.id(), sentId);
      processedMessages.recordIfAbsent(sentId);
    }
    return new MediaRecordOutcome(conversation, Optional.of(IngestResult.REPLIED));
  }

  /** Thread-view text for a media bubble. The caption (when present) is appended by the normal
   *  text pipeline as its own message, so the bubble carries only the attachment marker. */
  private static String inboundMediaPlaceholder(MediaPayload media, String language) {
    if (media.kind() == MediaKind.IMAGE) {
      return "en".equals(language) ? "[Image]" : "[Imagen]";
    }
    String label = "en".equals(language) ? "[Document]" : "[Documento]";
    return media.filename().isBlank() ? label : label + " " + media.filename();
  }

  /** Unique, S3-safe object name: a fresh id plus the sanitised original filename (or an
   *  extension inferred from the mimetype when the sender's filename is unavailable). */
  private String mediaObjectFilename(MediaPayload media, String mimetype) {
    String base = ids.newId();
    String original = media.filename().replaceAll("[^A-Za-z0-9._-]", "_");
    if (!original.isBlank()) {
      return base + "-" + original;
    }
    String ext = switch (mimetype == null ? "" : mimetype) {
      case "image/jpeg" -> ".jpg";
      case "image/png" -> ".png";
      case "image/webp" -> ".webp";
      case "application/pdf" -> ".pdf";
      default -> "";
    };
    return base + ext;
  }

  private String resolveText(IngestCommand command, Bot bot) {
    if (command.text() != null && !command.text().isBlank()) {
      return command.text();
    }
    // Media caption: only reached when recordInboundMedia let the turn continue — the attachment
    // is already persisted and this caption is the customer's actual message. An uncaptioned
    // photo has no words, so reuse the bracketed placeholder its bubble carries: the turn stays
    // non-blank and the model reads it right after the image block.
    if (command.media() != null) {
      return command.media().hasCaption()
          ? command.media().caption()
          : inboundMediaPlaceholder(command.media(), bot.language());
    }
    // A non-pledge button tap (or a pledge tap when the feature is off) falls through to here;
    // treat its visible label as the customer's text so the LLM can still respond.
    if (command.buttonReply() != null && !command.buttonReply().text().isBlank()) {
      return command.buttonReply().text();
    }
    if (command.audio() == null) {
      return "";
    }
    try {
      AudioMedia media = whatsapp.fetchAudioMedia(
          command.remoteJid().isManager() ? command.phoneNumberId()
              : bot.whatsappPhoneNumberId().orElseThrow(), command.audio().mediaId());
      String mimetype = media.mimetype() != null ? media.mimetype() : command.audio().mimetype();
      String transcribed = transcription.transcribe(media.base64(), mimetype);
      return transcribed == null ? "" : transcribed;
    } catch (AiSpendRefusedException ex) {
      // OpenAI is refused for this account (spec ai-allowance). With Anthropic still
      // allowed, only the voice note fails: null asks the customer to type it. With Anthropic
      // refused too, the placeholder rides to the AI turn, which answers with the cap notice
      // instead (spec 2026-10-06 §4).
      if (spendGuard.canSpend(bot.id().value(), AiProvider.ANTHROPIC)) {
        return null;
      }
      return "en".equals(bot.language())
          ? "[Voice note not transcribed]" : "[Audio no transcrito]";
    } catch (RuntimeException ex) {
      // Never swallow this silently: an invisible transcription failure is how a misconfigured
      // key dropped every voice note for three weeks with nothing in the logs.
      System.getLogger(getClass().getName()).log(System.Logger.Level.WARNING,
          "[voice] transcription failed for message " + command.messageId(), ex);
      return null;
    }
  }

  /** A voice note that produced no text: record the attempt so the dashboard shows the thread,
   *  and answer with a deterministic fallback asking the customer to type it — mirroring the
   *  unsupported-type branch's never-go-silent rule. On a paused thread the bubble is still
   *  recorded but nothing is sent, like every other automated path. */
  private IngestResult handleUntranscribedVoiceNote(Bot bot, IngestCommand command, Instant now) {
    Conversation conversation = resolveConversation(bot, command, now);
    conversation.appendUserMessage(MessageId.of(ids.newId()),
        "en".equals(bot.language()) ? "[Voice note not transcribed]" : "[Audio no transcrito]",
        now);
    if (conversation.isBotPaused()) {
      conversations.save(conversation);
      return IngestResult.IGNORED_BOT_PAUSED;
    }
    return sendDeterministicText(bot, command, conversation,
        BotMessages.voiceNoteFallback(bot.language()), now);
  }

  /** Every inbound path resolves its thread here. Spec 2026-09-09-muted-contacts §2: when the
   *  sender is a MUTED contact of this bot the thread is paused-by-contact BEFORE any branch
   *  runs, so the existing {@code isBotPaused()} branches (text, buttons, catalog orders, media,
   *  …) do the silencing with no new code paths, and the owner is offered one alert per burst
   *  of writing. The live admin line is exempt (an owner who synced an agenda containing their
   *  own number must not mute their own agent); Instagram jids have no phone to look up. */
  private Conversation resolveConversation(Bot bot, IngestCommand command, Instant now) {
    WhatsappJid jid = command.remoteJid();
    Conversation conversation = getOrCreateConversation(bot, jid, now);
    if (jid.isManager() || jid.isInstagram() || isLiveAdminLine(bot, jid)) {
      return conversation;
    }
    if (contacts.isMuted(bot.id(), jid.toE164())) {
      if (!conversation.isPausedByContact()) {
        conversation.pauseForContact(now);
        conversations.save(conversation);
      }
      // Before the paused branch appends this bubble: the thread's newest USER message is
      // still the previous one, which is the anchor the use case's 1h rule needs.
      ownerAlerts.recordMutedContactMessage(bot, conversation, command.text(), now);
    }
    return conversation;
  }

  /** Jid-shaped twin of {@code RunPendingAiTurnService.isLiveAdminLine}: the bot has a verified
   *  admin phone and this jid's digits are it. */
  static boolean isLiveAdminLine(Bot bot, WhatsappJid jid) {
    if (jid.isManager() || !bot.hasVerifiedAdminPhone() || jid.isInstagram()) {
      return false;
    }
    String digits = PhoneNumbers.digitsOnly(jid.value());
    return digits != null && digits.equals(bot.adminPhone().orElse(null));
  }

  private Conversation getOrCreateConversation(Bot bot, WhatsappJid jid, Instant now) {
    return conversations.findByBotIdAndJid(bot.id(), jid)
        .orElseGet(() -> {
          Conversation started =
              Conversation.start(ConversationId.of(ids.newId()), bot.id(), jid, now);
          if (!isLiveAdminLine(bot, jid)) {
            webhookEvents.publish(
                bot.id(), WebhookEventType.CUSTOMER_CREATED, WebhookPayloads.customer(started));
          }
          return started;
        });
  }

  /** Records a marketing opt-out/opt-in from an inbound keyword or unsubscribe button, persists the
   *  inbound message, and (unless the bot is paused) replies with a short confirmation — we are
   *  inside the 24h window because the customer just messaged us, so free-form text is allowed. */
  private IngestResult applyMarketingConsent(
      Bot bot, IngestCommand command, Conversation conversation, boolean optOut, String inbound,
      Instant now) {
    if (optOut) {
      conversation.optOutOfMarketing(now);
    } else {
      conversation.optIntoMarketing(now);
    }
    conversation.appendUserMessage(MessageId.of(ids.newId()), inbound, now);
    conversations.save(conversation);
    if (conversation.isBotPaused()) {
      return IngestResult.IGNORED_BOT_PAUSED;
    }
    String confirm = optOut
        ? BotMessages.marketingOptOutConfirmed(bot.language())
        : BotMessages.marketingOptInConfirmed(bot.language());
    String sentId = whatsapp.sendText(
        bot.whatsappPhoneNumberId().orElseThrow(), command.remoteJid(), confirm);
    if (sentId != null) {
      processedMessages.recordIfAbsent(sentId);
    }
    return IngestResult.REPLIED;
  }

  /** Answers a shared location with the regulated-parking (zona azul) verdict: persists the
   *  location as the inbound bubble, matches it against the zone dataset and replies with zone,
   *  max stay and — when the ORA is active — the tappable duration picker. Deterministic. */
  private IngestResult handleParkingLocation(Bot bot, IngestCommand command, Instant now) {
    LocationPayload location = command.location();
    Conversation conversation = resolveConversation(bot, command, now);
    StringBuilder trace = new StringBuilder(String.format(
        Locale.ROOT, "[Ubicación] %.6f, %.6f", location.latitude(), location.longitude()));
    if (!location.name().isBlank()) {
      trace.append(" — ").append(location.name());
    }
    if (!location.address().isBlank()) {
      trace.append(" (").append(location.address()).append(')');
    }
    conversation.appendUserMessage(MessageId.of(ids.newId()), trace.toString(), now);
    if (conversation.isBotPaused()) {
      conversations.save(conversation);
      return IngestResult.IGNORED_BOT_PAUSED;
    }
    Optional<ZoneMatch> nearest =
        parkingZones.nearestZone(location.latitude(), location.longitude());
    return sendParkingReply(
        bot, command, conversation, ParkingZoneMessages.replyForPoint(nearest, now), now);
  }

  /** Sends a composed parking reply: the verdict text, then (when the ORA is active and the spot
   *  is regulated) the interactive duration picker whose pick comes back as a PARK: payload. */
  private IngestResult sendParkingReply(
      Bot bot, IngestCommand command, Conversation conversation,
      ParkingZoneMessages.ParkingReply reply, Instant now) {
    com.expressai.domain.entity.Message replyMsg =
        conversation.appendAssistantMessage(MessageId.of(ids.newId()), reply.text(), now);
    conversations.save(conversation);
    String phoneNumberId = bot.whatsappPhoneNumberId().orElseThrow();
    String sentId = whatsapp.sendText(phoneNumberId, command.remoteJid(), reply.text());
    if (sentId != null) {
      conversations.attachWabaMessageId(replyMsg.id(), sentId);
      processedMessages.recordIfAbsent(sentId);
    }
    if (reply.hasPicker()) {
      // The verdict text is already out — a rejected picker (e.g. a Meta field-length rule we
      // missed) must not fail the whole turn, so the customer at least has the information.
      try {
        String pickerId = whatsapp.sendInteractiveList(
            phoneNumberId, command.remoteJid(), reply.durationPicker());
        if (pickerId != null) {
          processedMessages.recordIfAbsent(pickerId);
        }
      } catch (RuntimeException ex) {
        System.getLogger(getClass().getName())
            .log(System.Logger.Level.WARNING, "[parking] duration picker send failed", ex);
      }
    }
    return IngestResult.REPLIED;
  }

  /** Answers a tapped duration row ({@code PARK:<minutes>:<tarifa>}): starts a parking session
   *  (the enforcement record a warden checks by plate) and either issues the payment link right
   *  away — when the customer's matrícula is remembered from a previous session — or asks for it.
   *  The fee is recomputed from the tariff tables; the payload is never trusted for amounts. */
  private IngestResult handleParkingSelection(
      Bot bot, IngestCommand command, ParkingZoneMessages.Selection selection, String label) {
    Instant now = clock.now();
    Conversation conversation = resolveConversation(bot, command, now);
    String inbound = label == null || label.isBlank()
        ? "[Zona azul] " + selection.minutes() + " minutos" : label;
    conversation.appendUserMessage(MessageId.of(ids.newId()), inbound, now);
    if (conversation.isBotPaused()) {
      conversations.save(conversation);
      return IngestResult.IGNORED_BOT_PAUSED;
    }
    conversations.save(conversation);
    String phone = command.remoteJid().toE164().value();
    String rememberedPlate = parkingSessions.findLatestByBotAndPhone(bot.id(), phone)
        .flatMap(com.expressai.domain.entity.ParkingSession::plate)
        .orElse(null);
    com.expressai.domain.entity.ParkingSession session =
        com.expressai.domain.entity.ParkingSession.start(
            com.expressai.domain.id.ParkingSessionId.of(ids.newId()),
            bot.id(), conversation.id(), phone, rememberedPlate,
            selection.minutes(), selection.tarifa(), selection.priceCents(), now);
    parkingSessions.save(session);
    String reply = rememberedPlate != null
        ? ParkingZoneMessages.paymentReply(
            selection, rememberedPlate, session.id().value(), appBaseUrl)
        : ParkingZoneMessages.askPlateReply(selection);
    return sendDeterministicText(bot, command, conversation, reply, now);
  }

  /** A matrícula arriving as free text: completes (or corrects) the customer's latest parking
   *  session and issues the payment link; without a session, guides them to start one. */
  private IngestResult handleParkingPlate(
      Bot bot, IngestCommand command, Conversation conversation, String text, String plate,
      Instant now) {
    conversation.appendUserMessage(MessageId.of(ids.newId()), text, now);
    String phone = command.remoteJid().toE164().value();
    Optional<com.expressai.domain.entity.ParkingSession> latest =
        parkingSessions.findLatestByBotAndPhone(bot.id(), phone);
    if (latest.isEmpty()) {
      return sendDeterministicText(
          bot, command, conversation, ParkingZoneMessages.plateWithoutSessionReply(plate), now);
    }
    com.expressai.domain.entity.ParkingSession session = latest.get();
    session.attachPlate(plate, now);
    parkingSessions.save(session);
    String reply = ParkingZoneMessages.paymentReply(
        new ParkingZoneMessages.Selection(session.minutes(), session.tarifa()),
        plate, session.id().value(), appBaseUrl);
    return sendDeterministicText(bot, command, conversation, reply, now);
  }

  private IngestResult answerSpendCapped(
      Bot bot, Conversation conversation, Instant consumedThrough) {
    if (SpendCapNotice.alreadySent(conversation, bot.language(), clock.now(), zone)) {
      return IngestResult.SPEND_CAP_SILENT;
    }
    String notice = SpendCapNotice.text(bot.language());
    com.expressai.domain.entity.Message noticeMsg = conversation.appendAssistantMessage(
        MessageId.of(ids.newId()), notice, replyStampFor(consumedThrough));
    conversations.save(conversation);
    String sentId = whatsapp.sendText(
        bot.whatsappPhoneNumberId().orElseThrow(), conversation.jid(), notice);
    if (sentId != null) {
      conversations.attachWabaMessageId(noticeMsg.id(), sentId);
      processedMessages.recordIfAbsent(sentId);
    }
    return IngestResult.SPEND_CAP_NOTIFIED;
  }

  private IngestResult sendDeterministicText(
      Bot bot, IngestCommand command, Conversation conversation, String reply, Instant now) {
    com.expressai.domain.entity.Message replyMsg =
        conversation.appendAssistantMessage(MessageId.of(ids.newId()), reply, now);
    conversations.save(conversation);
    String sentId = conversation.isManager()
        || (conversation.isOwnerAdmin() && isLiveAdminLine(bot, command.remoteJid()))
        ? ownerDelivery.send(bot, conversation, reply)
        : whatsapp.sendText(bot.whatsappPhoneNumberId().orElseThrow(), command.remoteJid(), reply);
    if (sentId != null) {
      conversations.attachWabaMessageId(replyMsg.id(), sentId);
      processedMessages.recordIfAbsent(sentId);
    }
    return IngestResult.REPLIED;
  }

  /** Deterministic reply to a typed street/address that names a regulated street: zone verdict,
   *  max stay, live schedule and — when active — the duration picker. No exact point needed. */
  private IngestResult handleParkingStreetQuery(
      Bot bot, IngestCommand command, Conversation conversation, String text, ZoneMatch match,
      Instant now) {
    conversation.appendUserMessage(MessageId.of(ids.newId()), text, now);
    return sendParkingReply(
        bot, command, conversation, ParkingZoneMessages.replyForStreet(match, now), now);
  }

  private boolean sendCatalogMenu(
      Bot bot,
      IngestCommand command,
      String text,
      Conversation conversation,
      Instant now) {
    CatalogMenu menu = catalogMenuResolver.forBot(bot);
    if (!menu.matchesTrigger(text)) {
      return false;
    }

    // Deterministic send — no LLM in the loop, so the vacation directive never reaches it. The
    // list's own body ("elige lo que quieras y confirmamos tu pedido") is the customer-facing text
    // here, so the closure has to be prepended there, not just to the history bubble. The catalog
    // itself still goes out: describing what is for sale is exactly what the bot should keep
    // doing while closed.
    WhatsappGateway.ProductListMessage listMessage = menu.menuMessage();
    String confirmationText = menu.confirmationText();
    if (bot.onVacationAt(now)) {
      String closed = vacationCustomerReply(bot);
      listMessage = new WhatsappGateway.ProductListMessage(
          listMessage.catalogId(),
          listMessage.headerText(),
          closed + "\n\n" + listMessage.bodyText(),
          listMessage.footerText(),
          listMessage.sections());
      confirmationText = closed + "\n\n" + confirmationText;
    }

    conversation.appendUserMessage(MessageId.of(ids.newId()), text, now);
    com.expressai.domain.entity.Message menuMsg = conversation.appendAssistantMessage(
        MessageId.of(ids.newId()), confirmationText, now);
    conversations.save(conversation);

    String sentId = whatsapp.sendProductList(
        bot.whatsappPhoneNumberId().orElseThrow(),
        command.remoteJid(),
        listMessage);
    if (sentId != null) {
      conversations.attachWabaMessageId(menuMsg.id(), sentId);
      processedMessages.recordIfAbsent(sentId);
    }
    return true;
  }

  private boolean handleCatalogSelection(
      Bot bot, IngestCommand command, Conversation conversation, Instant now) {
    if (command.catalogSelection() == null) return false;
    if (!catalogMenuResolver.forBot(bot).isEnabled()) {
      return false;
    }

    String acknowledgement = catalogOrderFlow.selectionAcknowledgement(
        command.catalogSelection().displayTitle());
    com.expressai.domain.entity.Message ackMsg = conversation.appendAssistantMessage(
        MessageId.of(ids.newId()), acknowledgement, now);
    conversations.save(conversation);

    String sentId = whatsapp.sendText(
        bot.whatsappPhoneNumberId().orElseThrow(), command.remoteJid(), acknowledgement);
    if (sentId != null) {
      conversations.attachWabaMessageId(ackMsg.id(), sentId);
      processedMessages.recordIfAbsent(sentId);
    }
    return true;
  }

  /** Cart submitted from the WhatsApp shop catalog. We persist the raw order as a user message
   *  (so it is visible in conversation history and to the AI on subsequent turns), reply with a
   *  human-readable summary that asks the customer to confirm, and intentionally do NOT trigger
   *  any side effect (no email, no calendar event). The confirmation email is sent later, by the
   *  AI, only after the customer's free-text confirmation flows through the standard text path. */
  private boolean handleCatalogOrder(
      Bot bot, IngestCommand command, Conversation conversation, Instant now) {
    if (command.order() == null || !command.order().hasItems()) {
      return false;
    }

    List<CatalogOrderFlow.CartItem> currentCart = catalogOrderFlow.currentCart(conversation);
    Map<String, String> metaTitles = lookupCatalogTitles(bot, command.order());
    String orderUserMessage = formatOrderAsUserMessage(command.order(), currentCart, metaTitles);
    String summary = catalogOrderFlow.orderReceivedSummary(command.order(), currentCart, metaTitles);
    // Deterministic reply, no LLM in the loop — so neither the vacation directive nor the tool
    // guards apply, and the stock footer implies imminent fulfilment while asking for a payment
    // method. Lead with the closure. The order is still taken: the follow-up reply enters the
    // guarded LLM path, which is where money would actually move.
    summary = withClosureNotice(bot, summary, now);

    conversation.appendUserMessage(MessageId.of(ids.newId()), orderUserMessage, now);
    com.expressai.domain.entity.Message orderSummaryMsg =
        conversation.appendAssistantMessage(MessageId.of(ids.newId()), summary, now);
    conversations.save(conversation);

    String sentId = whatsapp.sendText(
        bot.whatsappPhoneNumberId().orElseThrow(), command.remoteJid(), summary);
    if (sentId != null) {
      conversations.attachWabaMessageId(orderSummaryMsg.id(), sentId);
      processedMessages.recordIfAbsent(sentId);
    }
    // No auto-trigger for Stripe Checkout: the order summary already prompts the customer to
    // confirm + share delivery/payment details, and their next reply enters the normal LLM path
    // with the order in conversation history. The LLM invokes create_order_checkout when the
    // operator's prompt says it's time — typically after explicit confirmation. Auto-firing here
    // bypassed the prompt and surprised customers; keeping it human-mediated.
    return true;
  }

  private String formatOrderAsUserMessage(
      OrderPayload order,
      List<CatalogOrderFlow.CartItem> cartItems,
      Map<String, String> titlesBySku) {
    StringBuilder out = new StringBuilder("[Pedido por catálogo de WhatsApp]");
    for (int i = 0; i < order.items().size(); i++) {
      OrderItem item = order.items().get(i);
      out.append("\n- ")
          .append(displayNameForSku(item.productRetailerId(), cartItems, i, titlesBySku))
          .append(" x")
          .append(item.quantity());
      if (item.unitPrice() > 0) {
        out.append(" @ ").append(String.format(java.util.Locale.ROOT, "%.2f", item.unitPrice()));
        if (item.currency() != null && !item.currency().isBlank()) {
          out.append(' ').append(item.currency());
        }
      }
    }
    if (!order.note().isBlank()) {
      out.append("\nNota: ").append(order.note());
    }
    return out.toString();
  }

  private String displayNameForSku(
      String sku,
      List<CatalogOrderFlow.CartItem> preferredItems,
      int index,
      Map<String, String> titlesBySku) {
    if (sku != null && titlesBySku != null) {
      String fromMeta = titlesBySku.get(sku);
      if (fromMeta != null && !fromMeta.isBlank()) {
        return fromMeta.trim();
      }
    }
    if (index >= 0 && index < preferredItems.size()) {
      String title = preferredItems.get(index).title();
      if (title != null && !title.isBlank()) {
        return title.trim();
      }
    }
    return catalogOrderFlow.displayNameForSku(sku);
  }

  private Map<String, String> lookupCatalogTitles(Bot bot, OrderPayload order) {
    if (order == null || order.items().isEmpty()) return Map.of();
    List<String> retailerIds = new ArrayList<>();
    for (OrderItem item : order.items()) {
      if (item.productRetailerId() != null && !item.productRetailerId().isBlank()) retailerIds.add(item.productRetailerId());
    }
    if (retailerIds.isEmpty()) return Map.of();
    Map<String, String> titles = new java.util.LinkedHashMap<>();
    catalogProducts.byRetailerId(bot.id(), retailerIds).forEach((sku, p) -> titles.put(sku, p.name()));
    return titles;
  }

  private boolean handleCheckout(
      Bot bot, IngestCommand command, String text, Conversation conversation, Instant now) {
    if (!catalogOrderFlow.isCheckoutRequest(text)
        || !catalogMenuResolver.forBot(bot).isEnabled()) {
      return false;
    }

    // Same deterministic bypass as handleCatalogOrder — and this footer asks outright for an
    // address and a payment method. Skipped on an empty cart, where checkoutSummary just says
    // "your cart is empty": leading that with "we're on holiday" answers a question nobody asked.
    boolean emptyCart = catalogOrderFlow.currentCart(conversation).isEmpty();
    String summary = catalogOrderFlow.checkoutSummary(conversation);
    if (!emptyCart) {
      summary = withClosureNotice(bot, summary, now);
    }
    conversation.appendUserMessage(MessageId.of(ids.newId()), text, now);
    com.expressai.domain.entity.Message checkoutMsg =
        conversation.appendAssistantMessage(MessageId.of(ids.newId()), summary, now);
    conversations.save(conversation);

    String sentId = whatsapp.sendText(
        bot.whatsappPhoneNumberId().orElseThrow(), command.remoteJid(), summary);
    if (sentId != null) {
      conversations.attachWabaMessageId(checkoutMsg.id(), sentId);
      processedMessages.recordIfAbsent(sentId);
    }
    return true;
  }

  /** Referral deep-link interceptor. Returns empty when the text carries no referral code (the
   *  normal flow continues); otherwise it resolves the referrer, checks eligibility, persists the
   *  referral + the referee's pending discount on a valid sign-up, replies immediately, and
   *  short-circuits the rest of the pipeline for this turn.
   *
   *  <p>Eligibility: the code must resolve to a different customer of this bot, and the sender must
   *  be a NEW contact who hasn't already been referred. "New" = no prior conversation history (the
   *  current inbound hasn't been appended yet when we sample it). */
  private Optional<IngestResult> handleReferralCode(
      Bot bot, IngestCommand command, Conversation conversation, String text, Instant now) {
    com.expressai.domain.valuetype.ReferralCampaignSettings settings = bot.referralCampaign();
    if (!settings.enabled()) {
      return Optional.empty(); // campaign off for this bot — let the message flow normally
    }
    Optional<String> codeOpt = ReferralCodeDetector.detect(text);
    if (codeOpt.isEmpty()) {
      return Optional.empty();
    }
    String code = codeOpt.get();

    // Sample "new contact" BEFORE appending the current message.
    boolean isNewContact = conversation.messages().isEmpty();
    conversation.appendUserMessage(MessageId.of(ids.newId()), text, now);

    Optional<Conversation> referrerOpt = conversations.findByBotIdAndReferralCode(bot.id(), code);
    int dailyCap = settings.maxNewReferralsPerDay();

    String reply;
    if (referrerOpt.isEmpty()) {
      reply = BotMessages.referralCodeUnknown(bot.language());
    } else if (referrerOpt.get().id().equals(conversation.id())) {
      reply = BotMessages.referralCodeSelf(bot.language());
    } else if (!isNewContact
        || referrals.findByRefereeConversationId(conversation.id()).isPresent()) {
      reply = BotMessages.referralNotEligible(bot.language());
    } else if (dailyCap > 0
        && referrals.countByBotIdCreatedSince(bot.id(), now.minus(Duration.ofHours(24)))
            >= dailyCap) {
      // Daily circuit breaker: too many new referrals accepted in the last 24h (likely abuse).
      // Don't create the referral; serve the customer normally with a neutral message.
      reply = BotMessages.referralTemporarilyUnavailable(bot.language());
    } else {
      Conversation referrer = referrerOpt.get();
      referrals.save(
          Referral.create(
              ReferralId.of(ids.newId()), bot.id(), referrer.id(), conversation.id(), code, now));
      ReferralDiscount refereeDiscount = ReferralDiscount.pending(
          ReferralDiscountId.of(ids.newId()),
          bot.id(),
          conversation.id(),
          settings.refereeDiscountPercent(),
          ReferralDiscount.Reason.REFERRED_SIGNUP,
          code,
          now);
      // The welcome reply below announces the discount, so the referee starts out notified.
      refereeDiscount.markCustomerNotified(now);
      referralDiscounts.save(refereeDiscount);
      reply =
          BotMessages.referralWelcome(
              bot.language(), referrer.displayPhone().orElse(null),
              settings.refereeDiscountPercent(), bot.batchPrepayEnabled());
    }

    com.expressai.domain.entity.Message replyMsg =
        conversation.appendAssistantMessage(MessageId.of(ids.newId()), reply, now);
    conversations.save(conversation);

    String sentId = whatsapp.sendText(
        bot.whatsappPhoneNumberId().orElseThrow(), command.remoteJid(), reply);
    if (sentId != null) {
      conversations.attachWabaMessageId(replyMsg.id(), sentId);
      processedMessages.recordIfAbsent(sentId);
    }
    return Optional.of(IngestResult.REPLIED);
  }

  /** Tells the LLM the referral programme exists so it can explain how a customer earns the reward
   *  (share your link → N invitees activate the daily reminder → reward) and hands them their link
   *  via the get_referral_link tool. Null when the campaign or milestone tier is off. */
  private static String buildReferralPromoContext(Bot bot) {
    com.expressai.domain.valuetype.ReferralCampaignSettings s = bot.referralCampaign();
    if (!s.enabled() || !s.reminderMilestoneEnabled()) {
      return null;
    }
    String reward = (s.milestoneRewardLabel() == null || s.milestoneRewardLabel().isBlank())
        ? ("en".equals(bot.language()) ? "a free reward" : "una recompensa gratis")
        : s.milestoneRewardLabel();
    if ("en".equals(bot.language())) {
      return "REFERRAL PROMO: customers can earn " + reward + ". HOW: they share their personal "
          + "referral link with friends, and when " + s.reminderMilestoneSize() + " of those friends "
          + "turn on the daily-menu reminder, the customer wins " + reward + " (no purchase needed). "
          + "When a customer asks how to get " + reward + ", how the promo/referrals work, or asks "
          + "for their link to share, CALL the get_referral_link tool to give them their personal "
          + "link and explain these rules in the bot's voice.";
    }
    return "PROMO DE REFERIDOS: los clientes pueden ganar " + reward + ". CÓMO: comparten su enlace "
        + "de referido personal con amig@s, y cuando " + s.reminderMilestoneSize() + " de esos "
        + "amig@s activan el recordatorio del menú diario, el cliente gana " + reward + " (sin "
        + "necesidad de comprar). Cuando un cliente pregunte cómo conseguir " + reward + ", cómo "
        + "funciona la promo/los referidos, o pida su enlace para compartir, LLAMA a la herramienta "
        + "get_referral_link para darle su enlace personal y explícale estas reglas con la voz del bot.";
  }

  /** Tells the LLM whether this phone number is a first-time buyer or a returning one, so the
   *  owner's personality can offer a first-purchase gift (e.g. 3 pão de queijo) only to new
   *  customers. The count is driven by the operator's "mark delivered" action. Only injected on
   *  FOOD_ORDERING bots (the same gate as the cutoff and batch automations): on a bot with no
   *  ordering surface the model has volunteered "no tenemos promociones de primera compra" to a
   *  customer who only said hello. */
  private static String buildPurchaseHistoryContext(Conversation conversation, String language) {
    int count = conversation.completedOrderCount();
    if ("en".equals(language)) {
      return count == 0
          ? "PURCHASE HISTORY: this customer is NEW — they have never bought before (this would be "
              + "their FIRST purchase). If the personality defines a first-purchase perk, apply it; "
              + "if it defines none, do not mention promotions or a first purchase at all."
          : "PURCHASE HISTORY: returning customer — they have already bought " + count
              + " time(s). Do NOT offer the first-purchase perk.";
    }
    return count == 0
        ? "HISTORIAL DE COMPRA: este cliente es NUEVO — nunca ha comprado (sería su PRIMERA "
            + "compra). Si la personalidad define un regalo o ventaja de primera compra, aplícalo; "
            + "si no define ninguno, no menciones promociones ni la primera compra."
        : "HISTORIAL DE COMPRA: cliente recurrente — ya ha comprado " + count
            + " vez(ces). NO ofrezcas el regalo de primera compra.";
  }

  private String referralDiscountDirective(Bot bot, Optional<ReferralDiscount> discount) {
    if (discount.isEmpty()) {
      return null;
    }
    int pct = discount.get().percentOff();
    // A reward the customer was never told about (e.g. the WhatsApp template notice could not go
    // out because they were outside the 24h window) gets announced as the FIRST thing the bot
    // says on their next message — the ingest marks them notified once this reply is sent.
    String announce = "";
    if (discount.get().customerNotifiedAt().isEmpty()) {
      announce = "en".equals(bot.language())
          ? "THE CUSTOMER DOES NOT KNOW YET: START your reply by announcing the good news — they "
              + "have earned a " + pct + "% discount on their next order. Then answer their "
              + "message normally. "
          : "EL CLIENTE AÚN NO LO SABE: EMPIEZA tu respuesta anunciando la buena noticia — ha "
              + "ganado un " + pct + "% de descuento en su próximo pedido. Después responde a su "
              + "mensaje con normalidad. ";
    }
    if (bot.batchPrepayEnabled()) {
      // Pay-first bots take Bizum prepayment ONLY — the discount is already baked into the
      // payment link's price, and the model must never suggest cash/card/transfer exist.
      if ("en".equals(bot.language())) {
        return announce
            + "ACTIVE REFERRAL DISCOUNT: this customer has a " + pct + "% discount. It is "
            + "applied AUTOMATICALLY inside their Bizum payment link — the link already charges "
            + "the discounted amount. When you quote the order show the original total, the "
            + pct + "% discount line and the final discounted amount. NEVER mention cash, card "
            + "or transfer — Bizum prepayment through the link is the ONLY way to pay.";
      }
      return announce
          + "DESCUENTO DE REFERIDO ACTIVO: este cliente tiene un " + pct + "% de descuento. Se "
          + "aplica AUTOMÁTICAMENTE en su enlace de pago Bizum — el enlace ya cobra el importe "
          + "rebajado. Cuando presupuestes el pedido muestra el total original, la línea de "
          + "descuento del " + pct + "% y el total final rebajado. NUNCA menciones efectivo, "
          + "tarjeta ni transferencia — el ÚNICO medio de pago es Bizum por adelantado mediante "
          + "el enlace.";
    }
    if ("en".equals(bot.language())) {
      return announce
          + "ACTIVE REFERRAL DISCOUNT: this customer has a " + pct + "% discount. When you quote "
          + "or confirm the order you MUST show the original total, the " + pct + "% discount line, "
          + "and the final amount to pay — it applies to ANY payment method (cash, transfer or "
          + "card). State the discounted total explicitly.";
    }
    return announce
        + "DESCUENTO DE REFERIDO ACTIVO: este cliente tiene un " + pct + "% de descuento. Cuando "
        + "presupuestes o confirmes el pedido DEBES mostrar el total original, la línea de "
        + "descuento del " + pct + "% y el total final a pagar — aplica a CUALQUIER medio de pago "
        + "(efectivo, transferencia o tarjeta). Di el total ya con descuento de forma explícita.";
  }

  /** Checkpoint-aware AI history. {@code dropLast} removes the turn's own just-appended user
   *  message; an uncaptioned photo appends none, so its media bubble must be kept. */
  /** One microsecond — the resolution of a Postgres {@code timestamptz}, so it survives the round
   *  trip and the reply always reloads as strictly later than what it answers. */
  private static final Duration REPLY_ORDERING_GAP = Duration.ofNanos(1_000);

  /** When to stamp the bot's reply: immediately after the last message the turn consumed, rather
   *  than whenever the model happened to finish.
   *
   *  <p>History is ordered by {@code createdAt} and {@link com.expressai.application.whatsapp.BurstTail#split} derives the next turn
   *  from the trailing run of USER messages, so this timestamp decides which side of the reply a
   *  concurrently-arriving message lands on. Two windows have to stay shut at once:
   *
   *  <ul>
   *    <li><b>Message loss.</b> A message that arrives while the LLM call is in flight was NOT in
   *        this turn's history and must be answered by a later turn. It sorts after the reply —
   *        and so stays in the tail — only because the reply is stamped back at
   *        {@code consumedThrough} instead of at completion time, seconds later. Stamping with the
   *        clock silently dropped it: the reply closed its tail, the next tick found nothing to
   *        say and deleted the row.
   *    <li><b>Duplicate reply.</b> A message that arrived before the history was loaded WAS
   *        consumed and must never be answered twice. It sorts before the reply because
   *        {@code consumedThrough} is the newest instant in the consumed tail, so the whole tail
   *        is behind the reply. Note this is why the tick's own {@code now} is not good enough:
   *        a message landing between the tick reading the clock and the worker loading history is
   *        consumed by the turn, yet would sort after a {@code now}-stamped reply and be answered
   *        again.
   *  </ul>
   *
   *  <p>The gap is deliberately the smallest value the database can represent. Every microsecond
   *  added widens the first window — the band in which a genuinely later message would still sort
   *  before the reply and be lost. A message landing in the very same microsecond as the stamp
   *  remains ambiguous, but that needs it to be persisted within 1µs of the previous one. */
  private static Instant replyStampFor(Instant consumedThrough) {
    return Objects.requireNonNull(consumedThrough, "consumedThrough").plus(REPLY_ORDERING_GAP);
  }

  private List<com.expressai.domain.entity.Message> priorHistory(
      Conversation conversation, boolean dropLast) {
    // Checkpoint-aware: after an order is marked delivered, only messages since that checkpoint are
    // replayed to the AI (older turns stay in the DB but out of the prompt).
    List<com.expressai.domain.entity.Message> recent = new ArrayList<>(
        conversation.recentMessagesForAiContext(HISTORY_LIMIT));
    if (dropLast && !recent.isEmpty()) {
      recent.remove(recent.size() - 1);
    }
    return recent;
  }

  private static Optional<Integration> enabled(List<Integration> all, IntegrationType type) {
    return all.stream().filter(i -> i.type() == type && i.isEnabled()).findFirst();
  }

  /** The enabled email-send transport for a bot: Gmail (OAuth) if present, else a generic SMTP
   *  account. Twin of {@code BotEmailSender.transportFor}/{@code sendBotEmail} — both must
   *  change together (plan 2a ruling: risk isolation over DRY; converge in 2b). */
  private static Optional<Integration> emailIntegration(List<Integration> all) {
    return enabled(all, IntegrationType.GMAIL).or(() -> enabled(all, IntegrationType.SMTP));
  }

  /** Sends an email through whichever transport backs {@code integration} (Gmail OAuth or SMTP). */
  private void sendBotEmail(Integration integration, Email to, String subject, String body) {
    if (integration.type() == IntegrationType.SMTP) {
      // No reply thread to attach to from this path — a fresh (non-reply) send.
      smtpMail.sendEmail(integration.smtpCredentials().orElseThrow(), to, subject, body, null);
    } else {
      mail.sendEmail(accessToken(integration), to, subject, body);
    }
  }

  private com.expressai.application.port.out.BotKnowledgeEntryRepository knowledgeEntries;

  @org.springframework.beans.factory.annotation.Autowired(required = false)
  public void setKnowledgeEntries(
      com.expressai.application.port.out.BotKnowledgeEntryRepository knowledgeEntries) {
    this.knowledgeEntries = knowledgeEntries;
  }

  /** Loads the bot's documents shaped for the LLM — see {@link BotKnowledgeLoader}. */
  private List<KnowledgeDocument> loadKnowledgeDocs(Bot bot) {
    BotKnowledgeLoader loader = new BotKnowledgeLoader(botAssets, botDocumentStorage);
    loader.setEntries(knowledgeEntries);
    return loader.loadKnowledgeDocs(bot);
  }

  /** Re-reads the customer's recent photos from our own bucket so the model can see them. Keyed
   *  by message id: the gateway renders each one in that message's history position, inside the
   *  cached conversation prefix. A photo we cannot fetch is simply omitted — the turn still gets
   *  an answer, the model just sees the bare "[Imagen]" placeholder. */
  private List<InboundImage> loadInboundImages(
      List<com.expressai.domain.entity.Message> history) {
    List<com.expressai.domain.entity.Message> candidates = new ArrayList<>();
    for (com.expressai.domain.entity.Message m : history) {
      // Image blocks belong on user turns; an operator's outbound attachment is not one.
      if (m.role() != MessageRole.USER) continue;
      if (m.mediaType().orElse(null) != MessageMediaType.IMAGE) continue;
      if (m.mediaStorageKey().isEmpty()) continue;
      String mime = m.mediaMimeType().orElse("").toLowerCase(Locale.ROOT);
      if (!SUPPORTED_IMAGE_MIME_TYPES.contains(mime)) continue;
      candidates.add(m);
    }
    if (candidates.size() > IMAGE_ATTACHMENT_LIMIT) {
      candidates = candidates.subList(
          candidates.size() - IMAGE_ATTACHMENT_LIMIT, candidates.size());
    }
    List<InboundImage> images = new ArrayList<>(candidates.size());
    for (com.expressai.domain.entity.Message m : candidates) {
      String storageKey = m.mediaStorageKey().orElseThrow();
      try {
        byte[] bytes = botDocumentStorage.download(storageKey);
        if (bytes == null || bytes.length == 0 || bytes.length > MAX_IMAGE_BYTES) continue;
        images.add(new InboundImage(
            m.id().value(),
            m.mediaMimeType().orElseThrow().toLowerCase(Locale.ROOT),
            bytes));
      } catch (RuntimeException ex) {
        // Archived bytes unreachable — answer the turn without the photo rather than failing it.
        System.getLogger(getClass().getName())
            .log(
                System.Logger.Level.WARNING,
                "[vision] inbound image download failed, answering text-only storageKey="
                    + storageKey,
                ex);
      }
    }
    return images;
  }

  private List<ToolResult> dispatchToolCalls(
      Bot bot,
      Conversation conversation,
      Optional<Integration> calendarIntegration,
      Optional<Integration> emailIntegration,
      List<ToolCall> calls) {
    List<ToolResult> results = new ArrayList<>(calls.size());
    for (ToolCall tc : calls) {
      try {
        results.add(switch (tc.name()) {
          case "check_calendar" -> handleCheckCalendar(calendarIntegration, tc);
          case "create_event" -> handleCreateEvent(bot, calendarIntegration, tc);
          case "send_email" -> handleSendEmail(bot, emailIntegration, tc);
          case "create_order_checkout" -> handleCreateOrderCheckout(bot, conversation, tc);
          case "confirm_order" -> handleConfirmOrder(bot, conversation, tc);
          case "get_referral_link" -> handleGetReferralLink(bot, conversation, tc);
          case "record_pledge" -> handleRecordPledge(bot, conversation, tc);
          case "set_reminder_preferences" -> handleSetReminderPreferences(bot, conversation, tc);
          case "set_oneshot_reminder" -> handleSetOneShotReminder(bot, conversation, tc);
          case "save_meal_plan_preferences" -> handleSaveMealPlanPreferences(bot, conversation, tc);
          case "send_meal_plan_calendar" -> handleSendMealPlanCalendar(bot, conversation, tc);
          case "book_appointment" -> handleBookAppointment(bot, conversation, calendarIntegration, tc);
          case CustomerMemoryTool.NAME -> handleRememberCustomerFact(conversation, tc);
          case "request_human_handoff" -> handleRequestHumanHandoff(bot, conversation, tc);
          default -> new ToolResult(tc.name(), "Unknown tool: " + tc.name());
        });
      } catch (RuntimeException ex) {
        results.add(new ToolResult(tc.name(),
            "Error: " + (ex.getMessage() == null ? "Unknown error" : ex.getMessage())));
      }
    }
    return results;
  }

  /** Routes a natural-language reminder-config request from the LLM into the same conversation
   *  mutations the strict keyword grammar uses. Returns a short string the LLM then rephrases
   *  in the bot's voice; we deliberately do NOT send a WhatsApp message here — the model's
   *  follow-up turn is what the customer sees. The conversation is saved so the change sticks
   *  even if the LLM follow-up fails. */
  /** Last-resort customer reply when the AI summary turn yields no text (see AiGateway
   *  javadoc): never lose a payment link the tools already created, and never send an
   *  English apology to a Spanish-speaking customer. */
  // Package-private: shared with the Instagram ingest (see FoodOrderingToolkit).
  static String fallbackToolReply(
      List<ToolResult> toolResults, String language) {
    boolean es = !"en".equalsIgnoreCase(language);
    java.util.regex.Matcher m = java.util.regex.Pattern.compile("https?://\\S+")
        .matcher(toolResults.stream()
            .map(ToolResult::result)
            .filter(java.util.Objects::nonNull)
            .collect(java.util.stream.Collectors.joining("\n")));
    if (m.find()) {
      String url = m.group().replaceAll("[.,)\\]]+$", "");
      return es
          ? "¡Listo! Aquí tienes tu enlace de pago 👉 " + url
          : "All set! Here is your payment link 👉 " + url;
    }
    return es
        ? "Lo siento, ha habido un problema técnico. ¿Puedes intentarlo de nuevo en un momento?"
        : "Sorry, something went wrong on our side. Please try again in a moment.";
  }

  private ToolResult handleSetReminderPreferences(
      Bot bot, Conversation conversation, ToolCall tc) {
    if (!bot.dailyReminderEnabled()) {
      return new ToolResult(tc.name(),
          "Error: the owner has not enabled the daily reminder feature on this bot. Tell the "
              + "customer politely that reminders are not available right now.");
    }
    Object enabledRaw = tc.args() == null ? null : tc.args().get("enabled");
    if (!(enabledRaw instanceof Boolean enabled)) {
      return new ToolResult(tc.name(), "Error: 'enabled' (boolean) is required");
    }

    Instant now = clock.now();
    if (!enabled) {
      // Guardrail against a misread opt-in: an enabled=false on a conversation that was never
      // subscribed must NOT confirm a cancellation. A clear opt-in ("quiero recibir el menú cada
      // día") was being answered with "tu suscripción ha sido cancelada" — the model latched onto
      // the message's negations and flipped the intent. There is nothing to cancel here, so steer
      // it back to the subscribe path instead of persisting a meaningless opt-out.
      if (!conversation.dailyReminderOptIn()) {
        return new ToolResult(tc.name(),
            "The customer is NOT currently subscribed to daily reminders, so there is nothing to "
                + "cancel — do NOT tell them their subscription was cancelled. If they are asking "
                + "to START receiving the daily menu, ask what local time they want it (do not call "
                + "this tool until you have the hour). Otherwise reply normally.");
      }
      conversation.optOutOfDailyReminder(now);
      conversations.save(conversation);
      return new ToolResult(tc.name(),
          "Opted out. Confirm to the customer that daily reminders are off and they can "
              + "re-enable them anytime by asking.");
    }

    Integer hourLocal = intArg(tc.args(), "hourLocal");
    if (hourLocal == null) {
      return new ToolResult(tc.name(),
          "Error: hourLocal is required when enabled=true. There is no system default. "
              + "Ask the customer what time they want the daily reminder before calling again.");
    }
    int minuteLocal = intArg(tc.args(), "minuteLocal") == null
        ? 0 : intArg(tc.args(), "minuteLocal");
    try {
      conversation.optIntoDailyReminder(hourLocal, minuteLocal, now);
    } catch (IllegalArgumentException ex) {
      return new ToolResult(tc.name(),
          "Error: " + ex.getMessage() + ". Ask the customer for a valid HH:MM time.");
    }
    conversations.save(conversation);

    // Referral campaign: count this activation toward the referrer's free-Monday-menu milestone
    // (only if this customer was referred and holds a +34 number). Best-effort — never block the
    // reminder confirmation.
    try {
      qualifyReferralReminder.onReminderActivated(bot.id(), conversation.id(), now);
    } catch (RuntimeException ignored) {
      // milestone accounting is best-effort
    }

    String hhmm = String.format(java.util.Locale.ROOT, "%02d:%02d", hourLocal, minuteLocal);
    return new ToolResult(tc.name(),
        "Subscribed. Daily reminder is scheduled for " + hhmm + " local time. Confirm to the "
            + "customer in the bot's voice, mention the time exactly as " + hhmm + ", and let "
            + "them know they can change the time anytime by asking.");
  }

  /** {@code remember_customer_fact}: applies the model's facts to this customer's memory and
   *  saves so the change sticks even if the LLM follow-up fails. Ungated — offered on every bot
   *  (spec 2026-09-07). The wording of the result is the model's only evidence of what happened. */
  private ToolResult handleRememberCustomerFact(Conversation conversation, ToolCall tc) {
    ToolResult result = CustomerMemoryTool.apply(conversation, tc, clock.now());
    conversations.save(conversation);
    return result;
  }

  /** Saves the customer's weekly meal-plan subscription from the LLM's
   *  {@code save_meal_plan_preferences} call. Merge semantics: an absent arg keeps the previously
   *  saved value (so "quita los champiñones" doesn't wipe the rest of the profile), while the
   *  send bookkeeping ({@code lastSentDate}) and the original opt-in timestamp always survive.
   *  Returns a short string the LLM rephrases in the bot's voice. */
  private ToolResult handleSaveMealPlanPreferences(Bot bot, Conversation conversation, ToolCall tc) {
    if (!bot.hasCapability(Bot.CAPABILITY_MEAL_PLANNER)) {
      return new ToolResult(tc.name(),
          "Error: the weekly meal planner is not enabled on this bot. Tell the customer politely "
              + "that meal plans are not available right now.");
    }
    Object enabledRaw = tc.args() == null ? null : tc.args().get("enabled");
    if (!(enabledRaw instanceof Boolean enabled)) {
      return new ToolResult(tc.name(), "Error: 'enabled' (boolean) is required");
    }

    Instant now = clock.now();
    MealPlannerSettings existing = conversation.mealPlanner().orElse(null);

    if (!enabled) {
      // Same guardrail as set_reminder_preferences: an enabled=false on a customer who was never
      // subscribed must NOT confirm a cancellation the model latched onto from a negation.
      if (existing == null || !existing.enabled()) {
        return new ToolResult(tc.name(),
            "The customer is NOT currently subscribed to the weekly meal plan, so there is "
                + "nothing to cancel — do NOT tell them it was cancelled. If they are asking to "
                + "START, gather their preferences first and call this tool with enabled=true.");
      }
      conversation.updateMealPlanner(existing.optedOut(), now);
      conversations.save(conversation);
      return new ToolResult(tc.name(),
          "Opted out. Confirm to the customer that the weekly meal plan is off; their "
              + "preferences are kept, so they can re-enable it anytime by asking.");
    }

    String dietaryRestrictions = tc.args().containsKey("dietaryRestrictions")
        ? stringArg(tc.args(), "dietaryRestrictions")
        : (existing == null ? null : existing.dietaryRestrictions());
    List<String> dislikes = stringListArg(tc.args(), "dislikes",
        existing == null ? List.of() : existing.dislikes());
    List<String> favorites = stringListArg(tc.args(), "favorites",
        existing == null ? List.of() : existing.favorites());
    Integer servings = intArg(tc.args(), "servings");
    if (servings == null && existing != null) {
      servings = existing.servings();
    }
    String noCookDay = tc.args().containsKey("noCookDay")
        ? stringArg(tc.args(), "noCookDay")
        : (existing == null ? null : existing.noCookDay());
    String sendDay = tc.args().containsKey("sendDay")
        ? stringArg(tc.args(), "sendDay")
        : (existing == null ? null : existing.sendDay());
    Integer sendHourLocal = intArg(tc.args(), "sendHourLocal");
    if (sendHourLocal == null && existing != null) {
      sendHourLocal = existing.sendHourLocal();
    }
    String notes = tc.args().containsKey("notes")
        ? stringArg(tc.args(), "notes")
        : (existing == null ? null : existing.notes());

    MealPlannerSettings updated;
    try {
      updated = new MealPlannerSettings(
          true,
          existing != null && existing.optedInAt() != null ? existing.optedInAt() : now,
          dietaryRestrictions,
          dislikes,
          favorites,
          servings,
          noCookDay,
          notes,
          sendDay,
          sendHourLocal,
          existing == null ? null : existing.lastSentDate());
    } catch (IllegalArgumentException ex) {
      return new ToolResult(tc.name(),
          "Error: " + ex.getMessage() + ". Fix the argument and call the tool again.");
    }
    conversation.updateMealPlanner(updated, now);
    conversations.save(conversation);

    return new ToolResult(tc.name(),
        "Saved. Current subscription state: " + updated.promptSummary()
            + " Confirm to the customer in the bot's voice what was saved — including when the "
            + "weekly plan arrives — and that they can change anything anytime by asking.");
  }

  /** Ships the presented weekly plan as a calendar file (.ics) from the LLM's
   *  {@code send_meal_plan_calendar} call. The document reaches the customer before the model's
   *  follow-up text; a WhatsApp upload/send failure propagates to {@code dispatchToolCalls}'
   *  generic catch and comes back to the model as an error result. */
  private ToolResult handleSendMealPlanCalendar(Bot bot, Conversation conversation, ToolCall tc) {
    if (!bot.hasCapability(Bot.CAPABILITY_MEAL_PLANNER)) {
      return new ToolResult(tc.name(),
          "Error: the meal planner is not enabled on this bot. Tell the customer politely that "
              + "calendar files are not available right now.");
    }
    List<MealPlanCalendar.Event> events;
    try {
      events = MealPlanCalendar.parseEvents(tc.args());
    } catch (IllegalArgumentException ex) {
      return new ToolResult(tc.name(),
          "Error: " + ex.getMessage() + ". Fix the events and call the tool again.");
    }
    MealPlanCalendarDelivery.Delivered delivered =
        new MealPlanCalendarDelivery(whatsapp, botDocumentStorage, ids)
            .deliver(bot, conversation, events, clock.now(), null);
    conversations.save(conversation);
    if (delivered.wamid() != null) {
      conversations.attachWabaMessageId(delivered.message().id(), delivered.wamid());
      processedMessages.recordIfAbsent(delivered.wamid());
    }
    return new ToolResult(tc.name(),
        "Calendar file sent as a document (" + events.size() + " dinners, "
            + events.get(0).date() + " to " + events.get(events.size() - 1).date() + "). "
            + "Briefly tell the customer the file is right above and that opening it saves the "
            + "dinners to their phone calendar (Google/Apple). Do not repeat the plan.");
  }

  /** Schedules a single-fire reminder for this conversation. The LLM hands us an ISO local
   *  datetime (computed against the TIME CONTEXT we injected in the system prompt) and a short
   *  instruction describing what to remind about; {@link ScheduleReminderService} holds the actual
   *  rule set (reminders-enabled gate, local-time parsing, menu-dish date resolution, the
   *  future-only and 30-day-cap checks) — the voice agent's {@code POST
   *  /api/internal/voice/reminders} runs through the exact same rules, so a fix made once (this
   *  logic has already carried two: the 30-day cap and the menu-dish date-arithmetic bug) can never
   *  drift between the two channels. This method only translates {@link ToolCall}'s untyped args in
   *  and the {@link ScheduleReminderUseCase.Result} back into the LLM-facing strings — unchanged
   *  from before the extraction, see {@code IngestIncomingWhatsappMessageServiceTest}. */
  public ToolResult handleSetOneShotReminder(
      Bot bot, Conversation conversation, ToolCall tc) {
    String fireAtIso = stringArg(tc.args(), "fireAtIso");
    String instruction = stringArg(tc.args(), "instruction");
    String menuDish = stringArg(tc.args(), "menuDish");
    ScheduleReminderUseCase.Result outcome = ScheduleReminderService.schedule(
        bot, conversation.id(), fireAtIso, instruction, menuDish, clock.now(), oneShotReminders,
        ids);
    return new ToolResult(tc.name(), reminderResultMessage(outcome));
  }

  private static String reminderResultMessage(ScheduleReminderUseCase.Result outcome) {
    if (outcome instanceof ScheduleReminderUseCase.Scheduled scheduled) {
      ZonedDateTime localFireAt = scheduled.fireAt().atZone(scheduled.zone());
      String when = String.format(
          java.util.Locale.ROOT,
          "%04d-%02d-%02d %02d:%02d",
          localFireAt.getYear(),
          localFireAt.getMonthValue(),
          localFireAt.getDayOfMonth(),
          localFireAt.getHour(),
          localFireAt.getMinute());
      return "Scheduled one-time reminder for " + when + " (bot local time). Confirm to the "
          + "customer in the bot's voice, repeating the exact date/time, and note this is a "
          + "single reminder (not daily).";
    }
    ScheduleReminderUseCase.Rejected rejected = (ScheduleReminderUseCase.Rejected) outcome;
    return switch (rejected.reason()) {
      case REMINDERS_DISABLED -> "Error: reminders are not enabled for this bot. Tell the "
          + "customer politely that reminders are not available right now.";
      case MISSING_FIRE_AT -> "Error: fireAtIso is required (YYYY-MM-DDTHH:MM).";
      case MISSING_INSTRUCTION -> "Error: instruction is required (short text).";
      case INVALID_FIRE_AT_FORMAT -> "Error: fireAtIso must be ISO local datetime "
          + "YYYY-MM-DDTHH:MM (no timezone offset).";
      case MENU_DISH_NOT_FOUND -> "Error: \"" + rejected.detail() + "\" is not on the weekly "
          + "menu within the next 30 days. Ask the customer to clarify which day they want the "
          + "reminder.";
      case NOT_IN_FUTURE ->
          "Error: fireAtIso must be in the future. Ask the customer for a future time.";
      case TOO_FAR_OUT ->
          "Error: fireAtIso is more than 30 days away. Confirm the date with the customer.";
    };
  }

  /** Books a dated customer event (a delivery slot, a doctor's visit, any dated service) from the
   *  LLM's confirmed {@code book_appointment} call. The internal {@link Appointment} row is the
   *  reminder scheduler's source of truth; when the owner's Google Calendar is connected the
   *  booking is also mirrored there — best-effort and write-only, so a failed mirror never fails
   *  the booking. The zone chain matches {@link #buildBotTimeContext} so the LLM-resolved local
   *  datetime converts with the same clock the TIME CONTEXT displayed. */
  // Package-private (not private) so IngestIncomingWhatsappMessageServiceTest can exercise it
  // directly, same as the file's existing tests do for buildBotTimeContext.
  ToolResult handleBookAppointment(
      Bot bot, Conversation conversation, Optional<Integration> calendarIntegration, ToolCall tc) {
    if (!bot.appointmentRemindersEnabled() || !bot.hasCapability(Bot.CAPABILITY_APPOINTMENTS)) {
      return new ToolResult(tc.name(),
          "Error: appointment booking is not enabled for this bot. Tell the customer politely "
              + "that bookings are not available right now.");
    }
    String appointmentAtIso = stringArg(tc.args(), "appointmentAtIso");
    String summary = stringArg(tc.args(), "summary");
    if (appointmentAtIso == null || appointmentAtIso.isBlank()) {
      return new ToolResult(tc.name(), "Error: appointmentAtIso is required (YYYY-MM-DDTHH:MM).");
    }
    if (summary == null || summary.isBlank()) {
      return new ToolResult(tc.name(), "Error: summary is required (short text).");
    }
    ZoneId zone = bot.dailyReminderTimezone()
        .or(bot::orderCutoffTimezone)
        .map(ZoneId::of)
        .orElse(bot.zone());
    LocalDateTime ldt;
    try {
      ldt = LocalDateTime.parse(appointmentAtIso);
    } catch (DateTimeParseException ex) {
      return new ToolResult(tc.name(),
          "Error: appointmentAtIso must be ISO local datetime YYYY-MM-DDTHH:MM (no timezone "
              + "offset).");
    }
    Instant now = clock.now();
    // Bookings stay open during a closure — what is refused is a booking whose OWN date falls
    // inside the window. Keying off the requested date rather than "is the closure running now" is
    // what makes a holiday set in advance usable: a Christmas closure entered in August must not
    // refuse every booking until January, and it must still refuse the ones landing on Boxing Day.
    Optional<VacationWindow> closedWindow =
        bot.vacation().filter(w -> w.isActiveOn(ldt.toLocalDate()));
    if (closedWindow.isPresent()) {
      VacationWindow window = closedWindow.get();
      LocalDate back = window.returnDate();
      // Present tense only while the closure is actually running; for a window still months out,
      // "we are on vacation until X" would be a plain lie the model would then repeat.
      return new ToolResult(tc.name(), bot.onVacationAt(now)
          ? "Error: the business is on vacation until " + back + ". Offer the customer a date "
              + "from " + back + " onward."
          : "Error: the business will be closed from " + window.start() + " to " + window.end()
              + ", so that date is not available. Offer the customer a date before "
              + window.start() + " or from " + back + " onward.");
    }
    Appointment appointment;
    try {
      appointment = Appointment.create(
          AppointmentId.of(ids.newId()), bot.id(), conversation.id(),
          ldt.atZone(zone).toInstant(), summary.trim(), now);
    } catch (IllegalArgumentException ex) {
      return new ToolResult(tc.name(),
          "Error: " + ex.getMessage() + ". Confirm the date and time with the customer.");
    }
    appointments.save(appointment);

    if (calendarIntegration.isPresent()) {
      try {
        Integration cal = calendarIntegration.get();
        CalendarEvent event = calendar.createEvent(
            accessToken(cal), CalendarGateway.calendarIdOf(cal), new NewEvent(
            summary.trim(),
            ldt.toLocalDate(),
            hhmm(ldt.getHour(), ldt.getMinute()),
            hhmm(ldt.plusHours(1).getHour(), ldt.plusHours(1).getMinute()),
            zone.getId()));
        if (event != null && event.id() != null && !event.id().isBlank()) {
          appointment.attachCalendarEvent(event.id());
          appointments.save(appointment);
        }
      } catch (RuntimeException ex) {
        // The mirror is a courtesy copy on the owner's calendar; the booking is already saved.
      }
    }

    ZonedDateTime localAt = appointment.appointmentAt().atZone(zone);
    String when = String.format(
        java.util.Locale.ROOT,
        "%04d-%02d-%02d %02d:%02d",
        localAt.getYear(),
        localAt.getMonthValue(),
        localAt.getDayOfMonth(),
        localAt.getHour(),
        localAt.getMinute());
    return new ToolResult(tc.name(),
        "Appointment saved for " + when + " (bot local time): \"" + summary.trim() + "\". The "
            + "customer will automatically be reminded about " + bot.appointmentReminderLeadHours()
            + " hours before it. Confirm the booking to the customer in the bot's voice, "
            + "repeating the exact date/time. Do not promise any other reminder.");
  }

  private static String hhmm(int hour, int minute) {
    return String.format(java.util.Locale.ROOT, "%02d:%02d", hour, minute);
  }

  /** Compact human-readable time context to drop into the system prompt so the LLM can resolve
   *  relative phrases ('en 30 min', 'mañana a las 9') against the bot's clock. Includes the
   *  bot's timezone explicitly so the model knows which clock to interpret. */
  // Package-private: shared with the Instagram ingest (see FoodOrderingToolkit).
  static String buildBotTimeContext(Bot bot, Instant now, String language) {
    ZoneId zone = bot.dailyReminderTimezone()
        .or(bot::orderCutoffTimezone)
        .map(ZoneId::of)
        .orElse(bot.zone());
    ZonedDateTime localNow = now.atZone(zone);
    ZonedDateTime localTomorrow = localNow.plusDays(1);
    String date = isoDate(localNow);
    String tomorrowDate = isoDate(localTomorrow);
    String time = String.format(
        java.util.Locale.ROOT, "%02d:%02d", localNow.getHour(), localNow.getMinute());
    String today = dayName(localNow.getDayOfWeek(), language);
    String tomorrow = dayName(localTomorrow.getDayOfWeek(), language);
    String base;
    if ("en".equals(language)) {
      base = "Bot timezone: " + zone.getId() + ". Today is " + today + ", " + date
          + "; tomorrow is " + tomorrow + ", " + tomorrowDate + ". Current local time: " + time
          + ". These day names are authoritative — use them verbatim and NEVER compute the weekday "
          + "yourself. When the customer asks for a relative time ('in 30 minutes', 'tomorrow at "
          + "9'), resolve it against this context before calling any reminder tool.";
    } else {
      base = "Zona horaria del bot: " + zone.getId() + ". Hoy es " + today + ", " + date
          + "; mañana es " + tomorrow + ", " + tomorrowDate + ". Hora local actual: " + time
          + ". Estos nombres de día son la verdad absoluta — úsalos tal cual y NUNCA calcules el día "
          + "de la semana por tu cuenta. Cuando el cliente pida una hora relativa ('en 30 minutos', "
          + "'mañana a las 9'), resuélvela con este contexto antes de invocar cualquier herramienta.";
    }
    String hours = buildOperatingHoursClause(bot, now, language);
    String vacation = buildVacationClause(bot, now, language);
    return joinNonBlank(base, hours, vacation);
  }

  /** Authoritative weekly operating-hours directive: the delivery/service schedule, whether the
   *  business is currently open, and the next available delivery/service day. Operating hours are
   *  the days the business delivers/serves — orders/bookings may be taken any day, but the bot must
   *  state fulfilment happens on the next available open day when today is closed or past the
   *  cutoff. Generic across business types — no food/kitchen assumptions. Empty string when the bot
   *  hasn't configured operating hours (so it's available always). The zone is the operating-hours
   *  timezone, falling back to the cutoff/reminder zone then UTC. */
  private static String buildOperatingHoursClause(Bot bot, Instant now, String language) {
    if (!bot.operatingHoursEnabled()) {
      return "";
    }
    ZoneId zone = bot.operatingHoursTimezone()
        .or(bot::orderCutoffTimezone)
        .or(bot::dailyReminderTimezone)
        .map(ZoneId::of)
        .orElse(bot.zone());
    ZonedDateTime localNow = now.atZone(zone);
    boolean openNow = bot.isOpenAt(localNow.toLocalDateTime());
    LocalDate nextOpen = bot.nextOpenDay(localNow.toLocalDate());
    String nextOpenDay = dayName(nextOpen.getDayOfWeek(), language);
    DayHours nextOpenHours = bot.operatingHours().get(nextOpen.getDayOfWeek());
    String nextOpenTime = nextOpenHours == null ? "" : nextOpenHours.open().toString();
    boolean en = "en".equals(language);
    String schedule = operatingScheduleText(bot, language);

    if (en) {
      return "BUSINESS DELIVERY/SERVICE HOURS (authoritative, timezone " + zone.getId() + "): "
          + schedule + ". These are the days/hours the business actually delivers or serves — "
          + "orders, bookings and reservations can be taken ANY day and time. Right now it is "
          + (openNow ? "OPEN" : "CLOSED") + " for delivery/service. The next available "
          + "delivery/service day is " + nextOpenDay + " " + isoDate(nextOpen)
          + (nextOpenTime.isEmpty() ? "" : " from " + nextOpenTime) + "."
          + " RULE: you MAY take and confirm an order/booking on any day, but you MUST tell the "
          + "customer the delivery/service happens on the next available day above whenever today "
          + "is closed for delivery or past the cutoff — never promise same-day delivery/service on "
          + "a closed day or after the cutoff. Use these days/times verbatim; never invent "
          + "availability.";
    }
    return "HORARIO DE ENTREGA/SERVICIO (autoritativo, zona horaria " + zone.getId() + "): "
        + schedule + ". Son los días/horas en que el negocio realmente entrega o atiende — los "
        + "pedidos, reservas y citas se pueden tomar CUALQUIER día y hora. Ahora mismo está "
        + (openNow ? "ABIERTO" : "CERRADO") + " para entrega/servicio. El próximo día disponible "
        + "de entrega/servicio es " + nextOpenDay + " " + isoDate(nextOpen)
        + (nextOpenTime.isEmpty() ? "" : " desde las " + nextOpenTime) + "."
        + " REGLA: PUEDES tomar y confirmar un pedido/reserva cualquier día, pero DEBES decirle al "
        + "cliente que la entrega/servicio es el próximo día disponible de arriba siempre que hoy "
        + "esté cerrado para entrega o ya haya pasado el cierre — nunca prometas entrega/servicio "
        + "el mismo día en un día cerrado o tras el cierre. Usa estos días/horas tal cual; nunca "
        + "inventes disponibilidad.";
  }

  /** Authoritative temporary-closure directive. The bot stays useful — catalog questions, order
   *  details, wellness/consultative flows all continue — but must not promise fulfilment before the
   *  return date and must not take money. Empty string when no closure is active, so the ordinary
   *  prompt is untouched outside the window.
   *
   *  <p>This SUPPLEMENTS the operating-hours clause rather than replacing it, and the two agree by
   *  construction: with the window active {@code isOpenAt} is false and {@code nextOpenDay} is the
   *  return date, so the hours clause already reports "CLOSED, next available day = return
   *  date". */
  private static String buildVacationClause(Bot bot, Instant now, String language) {
    if (!bot.onVacationAt(now)) {
      return "";
    }
    VacationWindow window = bot.vacation().orElseThrow();
    String back = window.returnDate().toString();
    String note = window.note();
    boolean en = "en".equals(language);
    if (en) {
      return "BUSINESS IS ON VACATION (authoritative, overrides any availability implied "
          + "elsewhere): closed for delivery, pickup and service until " + back + ", the first day "
          + "back. RULES while this is active: (1) NEVER promise, confirm or imply any delivery, "
          + "pickup, service or appointment before " + back + "; (2) NEVER ask for payment or send "
          + "a payment link — no exceptions, however much the customer insists; (3) DO keep helping"
          + " — answer questions about the catalog, prices, items and how the business works, "
          + "phrased for when we are back; (4) you MAY take the customer's order details in chat, "
          + "but say clearly it will be arranged from " + back + " onward, and offer to follow up "
          + "then; (5) never mention same-day cutoffs or urgency — they do not apply now."
          + (note == null ? "" : " Tell the customer, in your own words: " + note);
    }
    return "EL NEGOCIO ESTÁ DE VACACIONES (autoritativo, prevalece sobre cualquier disponibilidad "
        + "que se deduzca de otra parte): cerrado para entregas, recogidas y servicio hasta el "
        + back + ", primer día de vuelta. REGLAS mientras esté activo: (1) NUNCA prometas, "
        + "confirmes ni des a entender una entrega, recogida, servicio o cita antes del " + back
        + "; (2) NUNCA pidas el pago ni envíes un enlace de pago — sin excepciones, por mucho que "
        + "el cliente insista; (3) SÍ sigue ayudando — responde sobre la carta, precios, productos "
        + "y cómo funciona el negocio, hablando de cuando volvamos; (4) PUEDES tomar los datos del "
        + "pedido por chat, pero di claramente que se gestionará a partir del " + back + " y "
        + "ofrécete a escribirle entonces; (5) no menciones cierres del mismo día ni urgencia — "
        + "ahora no aplican."
        + (note == null ? "" : " Cuéntale al cliente, con tus palabras: " + note);
  }

  /** Renders the weekly schedule as "Mon 08:00–18:00, …, Sat closed, Sun closed" in the bot's
   *  language, Monday-first. */
  private static String operatingScheduleText(Bot bot, String language) {
    boolean en = "en".equals(language);
    Map<DayOfWeek, DayHours> schedule = bot.operatingHours();
    StringBuilder sb = new StringBuilder();
    for (DayOfWeek d : DayOfWeek.values()) {
      if (sb.length() > 0) sb.append(", ");
      sb.append(dayName(d, language)).append(' ');
      DayHours h = schedule.get(d);
      if (h == null) {
        sb.append(en ? "closed" : "cerrado");
      } else {
        sb.append(h.open()).append('–').append(h.close());
      }
    }
    return sb.toString();
  }

  /** States the authoritative dish(es) read straight from the owner's weekly menu table (per-date
   *  override → weekday rotation), so the conversational bot answers "what's the menu / what's for
   *  tomorrow" from the same source the daily reminder uses — never from the {@code {{feed}}} URL,
   *  which can serve a stale value for a different day. The headline is the day pledges currently
   *  count toward (for batch pre-order bots: today, or the next open day once the cutoff passed),
   *  followed by the upcoming days so the bot can answer about any near day. Returns null when the
   *  table has no menu for any upcoming day — the bot then simply doesn't claim a dish. */
  @Override
  public String buildMenuContext(Bot bot, Instant now, String language) {
    ZoneId menuZone = BatchServiceDates.zoneFor(bot, zone);
    LocalDate focusDate = bot.batchPreorderEnabled()
        ? BatchServiceDates.accepting(bot, now, zone)
        : now.atZone(menuZone).toLocalDate();
    String focusValue = bot.dailyReminderValueFor(focusDate).filter(v -> !v.isBlank())
        .orElse(null);

    // Rollover notice: on a batch bot, the order day is the *accepting* date, which the cutoff
    // pushes to a later day once today's window has closed (or today is shut). A customer replying
    // to a "today's dish" reminder after the cutoff would otherwise be silently confirmed for a
    // different day and dish. Flag it explicitly so the bot leads with the cutoff, names the real
    // service day, and contrasts today's now-unavailable dish.
    //
    // Suppressed during a closure, in step with buildOrderCutoffContext above: focusDate is then
    // always after today (nextOpenDay jumps past the window), so this fired at 08:00 too and told
    // the model "today's order window has closed" — the right conclusion for the wrong reason, and
    // the same same-day-cutoff talk the vacation clause forbids. The MENU headline still names the
    // real order day, and the vacation clause explains why it is that day.
    LocalDate today = now.atZone(menuZone).toLocalDate();
    String rolloverNotice = null;
    if (bot.batchPreorderEnabled() && focusValue != null && focusDate.isAfter(today)
        && !bot.onVacationAt(now)) {
      String todayDish = bot.dailyReminderValueFor(today).filter(v -> !v.isBlank()).orElse(null);
      String focusDayName = dayName(focusDate.getDayOfWeek(), language);
      if ("en".equals(language)) {
        StringBuilder rb = new StringBuilder("CUTOFF ROLLOVER (state this FIRST when the customer "
            + "orders or asks about today): today's order window has closed, so this order is for "
            + focusDayName + " " + focusDate + " (" + focusValue + "), NOT today.");
        if (todayDish != null) {
          rb.append(" Today's dish (").append(todayDish).append(") can no longer be ordered.");
        }
        rb.append(" Make the day and dish unmistakable before confirming, so the customer is never "
            + "surprised by a different dish than the one they replied to.");
        rolloverNotice = rb.toString();
      } else {
        StringBuilder rb = new StringBuilder("AVISO DE CIERRE (dilo PRIMERO cuando el cliente pida o "
            + "pregunte por hoy): el cierre de pedidos de hoy ya pasó, así que este pedido es para "
            + "el " + focusDayName + " " + focusDate + " (" + focusValue + "), NO para hoy.");
        if (todayDish != null) {
          rb.append(" El plato de hoy (").append(todayDish).append(") ya no se puede pedir.");
        }
        rb.append(" Deja claro el día y el plato antes de confirmar, para que el cliente nunca se "
            + "lleve un plato distinto al que respondió.");
        rolloverNotice = rb.toString();
      }
    }

    // Upcoming dishes for the next week, resolved per date from the table (overrides + rotation),
    // skipping days with no menu configured (closed days). Excludes the focus day to avoid repeating
    // it — it is already the headline.
    StringBuilder upcoming = new StringBuilder();
    for (int i = 1; i <= 7; i++) {
      LocalDate d = focusDate.plusDays(i);
      String v = bot.dailyReminderValueFor(d).filter(s -> !s.isBlank()).orElse(null);
      if (v == null) {
        continue;
      }
      if (upcoming.length() > 0) {
        upcoming.append("; ");
      }
      upcoming.append(dayName(d.getDayOfWeek(), language)).append(' ').append(d)
          .append(" → ").append(v);
    }

    if (focusValue == null && upcoming.length() == 0) {
      return null;
    }

    String headLabel = bot.batchPreorderEnabled()
        ? ("en".equals(language) ? "Order day" : "Día de pedido")
        : ("en".equals(language) ? "Today" : "Hoy");
    String focusDay = dayName(focusDate.getDayOfWeek(), language);

    if ("en".equals(language)) {
      StringBuilder sb = new StringBuilder("MENU (authoritative — read from the owner's weekly "
          + "menu table; this is the ONLY source of truth for dishes. NEVER invent, guess, or "
          + "carry a dish over from another day, and ignore any dish you may have mentioned before "
          + "that conflicts with this).");
      if (focusValue != null) {
        sb.append(' ').append(headLabel).append(": ").append(focusDay).append(' ').append(focusDate)
            .append(" → ").append(focusValue).append('.');
      }
      if (upcoming.length() > 0) {
        sb.append(" Upcoming menu: ").append(upcoming).append('.');
      }
      sb.append(" Answer every menu / \"what's for <day>\" / \"what's tomorrow\" question strictly "
          + "from this table.");
      if (rolloverNotice != null) {
        sb.append(' ').append(rolloverNotice);
      }
      return sb.toString();
    }
    StringBuilder sb = new StringBuilder("MENÚ (autoritativo — leído de la tabla de menú semanal "
        + "del propietario; es la ÚNICA fuente de verdad sobre los platos. NUNCA inventes, adivines "
        + "ni traslades un plato de otro día, e ignora cualquier plato que hayas mencionado antes "
        + "que contradiga esto).");
    if (focusValue != null) {
      sb.append(' ').append(headLabel).append(": ").append(focusDay).append(' ').append(focusDate)
          .append(" → ").append(focusValue).append('.');
    }
    if (upcoming.length() > 0) {
      sb.append(" Próximos días: ").append(upcoming).append('.');
    }
    sb.append(" Responde a toda pregunta de menú / \"qué hay el <día>\" / \"qué hay mañana\" "
        + "únicamente a partir de esta tabla.");
    if (rolloverNotice != null) {
      sb.append(' ').append(rolloverNotice);
    }
    return sb.toString();
  }

  /** Joins the non-blank directive blocks with blank-line separators; null if none. */
  // Package-private: shared with the Instagram ingest (see FoodOrderingToolkit).
  static String joinNonBlank(String... blocks) {
    StringBuilder sb = new StringBuilder();
    for (String b : blocks) {
      if (b != null && !b.isBlank()) {
        if (sb.length() > 0) sb.append("\n\n");
        sb.append(b);
      }
    }
    return sb.length() == 0 ? null : sb.toString();
  }

  private static String isoDate(ZonedDateTime t) {
    return isoDate(t.toLocalDate());
  }

  private static String isoDate(LocalDate d) {
    return String.format(
        java.util.Locale.ROOT, "%04d-%02d-%02d", d.getYear(), d.getMonthValue(), d.getDayOfMonth());
  }

  /** Hard, computed same-day-cutoff directive for the system prompt. Returns null when the bot
   *  hasn't enabled the cutoff (or is missing its config). When the bot's current local time is
   *  at/after the cutoff, the rule forbids offering delivery for today under any circumstances;
   *  before the cutoff it reminds the model that same-day closes at that time. Stated imperatively
   *  on purpose — a soft note in personality was getting bypassed (customer complaint). */
  /** Hard, computed batch pre-order directive for the system prompt. Returns null when the bot
   *  doesn't run batch pre-orders. When it does, it tells the model the current pledged tally
   *  ({@code total}/{@code min} rations for the accepting delivery day) and that orders are PLEDGES,
   *  not closed sales — no payment/checkout until the kitchen is confirmed at the cutoff. This is
   *  what stops a conversational order from silently bypassing the minimum-batch condition. */
  @Override
  public String buildBatchPreorderContext(Bot bot, Instant now, String language) {
    if (!bot.batchPreorderEnabled()) {
      return null;
    }
    LocalDate serviceDate = BatchServiceDates.accepting(bot, now, zone);
    // A closure stands the batch rules down, exactly as it does the cutoff directive above. This
    // block is where the pay-first bot is told to sell: "llama a record_pledge — la herramienta
    // devuelve el enlace de pago Bizum; reenvíalo TAL CUAL" and "los EXTRAS … se pueden comprar en
    // CUALQUIER momento: genera su pedido con create_order_checkout" — both marked NON-NEGOTIABLE,
    // both directly contradicting the vacation clause's rule (2) in the same prompt. No money can
    // actually move (record_pledge and create_order_checkout hard-refuse), so the failure mode is
    // a model that offers a payment link, is refused by its own tool, and contradicts itself to
    // the customer mid-conversation. The paid tally is no better: "faltan 10 raciones PAGADAS" is
    // an urgency lever nobody can act on, which is rule (5).
    //
    // Nothing load-bearing is lost — the vacation clause carries the closure and the return date,
    // the operating-hours clause carries the shifted next open day, and buildMenuContext still
    // names the real order day — except the ration price, which lives nowhere else in the prompt.
    // See closedBatchPriceNote.
    if (bot.onVacationAt(now)) {
      return closedBatchPriceNote(bot, serviceDate, language);
    }
    String serviceDay = dayName(serviceDate.getDayOfWeek(), language);
    boolean prepay = bot.batchPrepayEnabled();
    int total = (prepay
            ? pledges.sumPaidRationsByBotIdAndServiceDate(bot.id(), serviceDate)
            : pledges.sumRationsByBotIdAndServiceDate(bot.id(), serviceDate))
        + manualOrders.sumRationsByBotIdAndServiceDate(bot.id(), serviceDate);
    int min = bot.batchMinRations();
    boolean open = total >= min;
    int remaining = Math.max(0, min - total);
    String cutoff = (bot.orderCutoffEnabled() && bot.orderCutoffHour().isPresent())
        ? String.format(java.util.Locale.ROOT, "%02d:%02d",
            bot.orderCutoffHour().get(), bot.orderCutoffMinute().orElse(0))
        : null;

    if (prepay) {
      return buildPrepayBatchContext(
          bot, language, serviceDay, serviceDate, total, min, open, remaining, cutoff);
    }

    if ("en".equals(language)) {
      String cutoffClause = cutoff != null ? "by the " + cutoff + " cutoff" : "by the daily cutoff";
      String status = open
          ? "The minimum is already reached — the kitchen is CONFIRMED for " + serviceDay + " "
              + serviceDate + "."
          : remaining + " more ration(s) are needed to open the kitchen for " + serviceDay + " "
              + serviceDate + ".";
      return "BATCH PRE-ORDER RULE (NON-NEGOTIABLE). This is a pooled pre-order: the kitchen only "
          + "cooks if a minimum of " + min + " rations is pledged " + cutoffClause + ". Current "
          + "tally for " + serviceDay + " " + serviceDate + ": " + total + "/" + min + " rations. "
          + status + " PROACTIVELY: the moment the customer wants to order or asks about ordering "
          + "or a delivery day, you MUST explain this pre-order condition FIRST (state the minimum "
          + "and the current " + total + "/" + min + " tally) before discussing menu, prices or "
          + "timing — do not just answer the timing question. When the customer DOES order, treat "
          + "it as a PLEDGE, not a closed sale: record it with the record_pledge tool, do NOT send "
          + "payment links. CONFIRMATION REQUIRED: only record a pledge once the customer has "
          + "clearly said they want to order AND told you an explicit number of rations. NEVER "
          + "assume, guess or default the quantity (do not record 1 by default) — if they want "
          + "food but have not given a number, ASK how many rations they want and wait for their "
          + "answer before recording. A greeting, a question, an unclear, unrelated or off-topic "
          + "message is NOT an order — never record a pledge for it; just reply normally. Tell the "
          + "customer how many more rations are needed, and that you'll confirm (and arrange "
          + "payment) after the cutoff, only if the minimum is reached.";
    }
    String cutoffClause = cutoff != null ? "antes del cierre de las " + cutoff
        : "antes del cierre del día";
    String status = open
        ? "Ya se ha alcanzado el mínimo — la cocina está CONFIRMADA para el " + serviceDay + " "
            + serviceDate + "."
        : "Faltan " + remaining + " ración(es) para abrir la cocina del " + serviceDay + " "
            + serviceDate + ".";
    return "REGLA DE PRE-PEDIDO EN LOTE (NO NEGOCIABLE). Es un pre-pedido por lote: la cocina solo "
        + "cocina si se alcanza un mínimo de " + min + " raciones " + cutoffClause + ". Estado "
        + "actual para el " + serviceDay + " " + serviceDate + ": " + total + "/" + min
        + " raciones. " + status + " DE FORMA PROACTIVA: en cuanto el cliente quiera pedir o "
        + "pregunte por pedir o por un día de entrega, DEBES explicarle primero esta condición de "
        + "pre-pedido (di el mínimo y el conteo actual " + total + "/" + min + ") ANTES de hablar "
        + "del menú, precios u horarios — no te limites a responder la pregunta del día. Cuando el "
        + "cliente SÍ pida, trátalo como una RESERVA (pre-pedido), no una venta cerrada: regístralo "
        + "con la herramienta record_pledge y NO envíes enlaces de pago. CONFIRMACIÓN OBLIGATORIA: "
        + "solo registra una reserva cuando el cliente haya dicho claramente que quiere pedir Y te "
        + "haya indicado un número EXPLÍCITO de raciones. NUNCA supongas, adivines ni asumas la "
        + "cantidad por defecto (no registres 1 por defecto) — si quiere comida pero no ha dado un "
        + "número, PREGÚNTALE cuántas raciones quiere y espera su respuesta antes de registrar. Un "
        + "saludo, una pregunta, un mensaje confuso, ajeno o fuera de tema NO es un pedido — no "
        + "registres ninguna reserva por eso; responde con normalidad. Dile cuántas raciones faltan "
        + "y que confirmarás (y gestionarás el pago) tras el cierre, solo si se alcanza el mínimo.";
  }

  /** The one fact worth keeping from the batch directive while a closure is active: the price per
   *  ration. {@link #buildPrepayBatchContext} is the ONLY place it reaches the prompt — the menu
   *  context names the dish but not its price, and the catalog options cover catalog extras, not
   *  the daily ración — so suppressing the block outright would leave the model unable to answer
   *  "¿cuánto cuesta?" except by inventing a number. The vacation clause explicitly instructs it
   *  to keep answering price questions (rule 3) and to keep taking order details (rule 4), both of
   *  which need this.
   *
   *  <p>Deliberately inert: a single fact, no tally, no minimum, no cutoff, no payment method, no
   *  tool name, and an explicit hand-off to the vacation clause as the sole authority on ordering.
   *  The price is resolved for the service date, which mid-closure is the return day — so it is
   *  the price the customer will actually pay when the business reopens.
   *
   *  <p>Null for classic (pay-at-delivery) batch bots: they carry no ration price at all, so there
   *  is nothing to preserve and the block is suppressed outright. */
  private static String closedBatchPriceNote(Bot bot, LocalDate serviceDate, String language) {
    if (!bot.batchPrepayEnabled()) {
      return null;
    }
    long priceMinor = bot.rationPriceFor(serviceDate).orElse(0L);
    if (priceMinor <= 0) {
      return null;
    }
    String price = String.format(java.util.Locale.ROOT, "%.2f €", priceMinor / 100.0);
    return "en".equals(language)
        ? "REFERENCE PRICE (informational only): each ration costs " + price + ". Quote it if the "
            + "customer asks about prices. Everything about ordering and payment is governed by "
            + "the vacation rule above."
        : "PRECIO DE REFERENCIA (solo informativo): cada ración cuesta " + price + ". Dilo si el "
            + "cliente pregunta por precios. Todo lo relativo a pedir y pagar lo marca la regla de "
            + "vacaciones de arriba.";
  }

  /** Pay-first variant of the batch pre-order directive: orders must be PAID up front (Bizum via
   *  the record_pledge payment link) — no cash, no card, no transfer — and unpaid orders are never
   *  delivered. The tally counts PAID rations only. */
  private static String buildPrepayBatchContext(
      Bot bot, String language, String serviceDay, LocalDate serviceDate, int total, int min,
      boolean open, int remaining, String cutoff) {
    // The day's dish price (per-dish override/weekly, else the flat batch price) so the bot quotes
    // the exact amount the customer will be charged for that service date.
    long priceMinor = bot.rationPriceFor(serviceDate).orElse(0L);
    String price = String.format(java.util.Locale.ROOT, "%.2f €", priceMinor / 100.0);
    String feeClause = bot.batchPrepayDeliveryFeeMinor()
        .map(fee -> {
          String feeStr = String.format(java.util.Locale.ROOT, "%.2f €", fee / 100.0);
          return "en".equals(language)
              ? " Pickup is FREE; home delivery costs " + feeStr + " extra per order — the "
                  + "customer picks pickup or delivery ON the payment page (do not add the fee "
                  + "yourself when quoting; say the ración price and mention the optional "
                  + feeStr + " delivery fee)."
              : " La recogida en el local es GRATIS; la entrega a domicilio cuesta " + feeStr
                  + " extra por pedido — el cliente elige recogida o entrega EN la página de "
                  + "pago (no sumes tú la tarifa al presupuestar; di el precio por ración y "
                  + "menciona la tarifa opcional de entrega de " + feeStr + ").";
        })
        .orElse("");
    if ("en".equals(language)) {
      String cutoffClause = cutoff != null ? "by the " + cutoff + " cutoff" : "by the daily cutoff";
      String status = open
          ? "The minimum is already reached — the kitchen is CONFIRMED for " + serviceDay + " "
              + serviceDate + "."
          : remaining + " more PAID ration(s) are needed to open the kitchen for " + serviceDay
              + " " + serviceDate + ".";
      return "PAY-FIRST BATCH PRE-ORDER RULE (NON-NEGOTIABLE). This is a pooled pre-order that "
          + "must be PAID IN ADVANCE: the kitchen only cooks if a minimum of " + min
          + " PAID rations is reached " + cutoffClause + ". Each ration costs " + price + ". "
          + "Current PAID tally for " + serviceDay + " " + serviceDate + ": " + total + "/" + min
          + " rations. " + status + " PAYMENT POLICY (state it whenever ordering comes up): the "
          + "ONLY accepted payment method is Bizum, paid up front through the payment link — NO "
          + "cash, NO card, NO bank transfer, NO pay-at-delivery. This applies to EVERYTHING the "
          + "business sells — the daily menu AND every extra catalog product alike; NEVER claim "
          + "any other method is accepted for anything. An order without a completed "
          + "payment does NOT count and is NEVER delivered. If a customer asks to pay any other "
          + "way, politely refuse and re-send the Bizum link. WHEN THE CUSTOMER ORDERS: once they "
          + "clearly confirm they want to order AND state an explicit number of rations, call "
          + "record_pledge — the tool returns the Bizum payment link; relay it VERBATIM along "
          + "with the total to pay. NEVER assume or default the quantity; if they haven't given a "
          + "number, ask first. A greeting or question is NOT an order. After they pay, an "
          + "automatic confirmation message arrives in this chat — do not claim the payment is "
          + "confirmed before that." + feeClause
          + " SCOPE OF THIS RULE: the batch system (minimum, paid tally, record_pledge, daily "
          + "cutoff) covers ONLY the daily menu. Catalog EXTRAS (products outside the daily "
          + "menu) carry NO pledge, NO minimum and NO cutoff — they can be bought at ANY time: "
          + "build their order with create_order_checkout, which returns its own Bizum payment "
          + "link (Bizum-only applies to them too). Do NOT call record_pledge for extras and do "
          + "NOT count them toward the rations tally.";
    }
    String cutoffClause = cutoff != null ? "antes del cierre de las " + cutoff
        : "antes del cierre del día";
    String status = open
        ? "Ya se ha alcanzado el mínimo — la cocina está CONFIRMADA para el " + serviceDay + " "
            + serviceDate + "."
        : "Faltan " + remaining + " ración(es) PAGADAS para abrir la cocina del " + serviceDay
            + " " + serviceDate + ".";
    return "REGLA DE PRE-PEDIDO CON PAGO POR ADELANTADO (NO NEGOCIABLE). Es un pre-pedido por "
        + "lote que se PAGA POR ADELANTADO: la cocina solo cocina si se alcanza un mínimo de "
        + min + " raciones PAGADAS " + cutoffClause + ". Cada ración cuesta " + price + ". "
        + "Estado actual de raciones PAGADAS para el " + serviceDay + " " + serviceDate + ": "
        + total + "/" + min + ". " + status + " POLÍTICA DE PAGO (dila siempre que se hable de "
        + "pedir): el ÚNICO método de pago aceptado es Bizum, por adelantado mediante el enlace "
        + "de pago — NI efectivo, NI tarjeta, NI transferencia, NI pago en la entrega. Esto "
        + "aplica a TODO lo que vende el negocio — tanto el menú del día como CUALQUIER producto "
        + "extra del catálogo; NUNCA digas que se acepta otro método para nada. Un pedido "
        + "sin pago completado NO cuenta y NUNCA se entrega. Si el cliente pide pagar de otra "
        + "forma, recházalo con amabilidad y reenvíale el enlace de Bizum. CUANDO EL CLIENTE "
        + "PIDA: en cuanto confirme claramente que quiere pedir Y diga un número EXPLÍCITO de "
        + "raciones, llama a record_pledge — la herramienta devuelve el enlace de pago Bizum; "
        + "reenvíalo TAL CUAL junto con el total a pagar. NUNCA supongas ni asumas la cantidad; "
        + "si no ha dado un número, pregunta primero. Un saludo o una pregunta NO es un pedido. "
        + "Cuando pague, llegará a este chat un mensaje automático de confirmación — no digas que "
        + "el pago está confirmado antes de que llegue." + feeClause
        + " ÁMBITO DE ESTA REGLA: el sistema de lote (mínimo, raciones pagadas, record_pledge, "
        + "cierre del día) cubre SOLO el menú del día. Los EXTRAS del catálogo (productos fuera "
        + "del menú del día) NO llevan pledge, NI mínimo, NI cierre — se pueden comprar en "
        + "CUALQUIER momento: genera su pedido con create_order_checkout, que devuelve su propio "
        + "enlace de pago Bizum (para ellos también SOLO Bizum). NO llames a record_pledge para "
        + "extras y NO los cuentes en el total de raciones.";
  }

  // Package-private: shared with the Instagram ingest (see FoodOrderingToolkit).
  static String buildOrderCutoffContext(Bot bot, Instant now, String language) {
    // A temporary closure outranks the daily cutoff. Mid-closure there is no same-day delivery to
    // negotiate, so this block would otherwise sit in the same prompt as the vacation clause and
    // contradict its rule (5) ("never mention same-day cutoffs") — with its own NON-NEGOTIABLE
    // framing, and before the cutoff hour it actively sells today ("you can still accept orders
    // for today"). Nothing is lost by dropping it: the vacation clause carries the return date and
    // the operating-hours clause already reports the shifted next open day.
    if (bot.onVacationAt(now)) {
      return null;
    }
    if (!bot.orderCutoffEnabled()
        || bot.orderCutoffHour().isEmpty()
        || bot.orderCutoffTimezone().isEmpty()) {
      return null;
    }
    ZoneId zone;
    try {
      zone = ZoneId.of(bot.orderCutoffTimezone().get());
    } catch (RuntimeException ex) {
      return null;
    }
    ZonedDateTime localNow = now.atZone(zone);
    int hour = bot.orderCutoffHour().get();
    int minute = bot.orderCutoffMinute().orElse(0);
    boolean past = (localNow.getHour() * 60 + localNow.getMinute()) >= (hour * 60 + minute);
    String cutoff = String.format(java.util.Locale.ROOT, "%02d:%02d", hour, minute);
    String nowStr =
        String.format(java.util.Locale.ROOT, "%02d:%02d", localNow.getHour(), localNow.getMinute());
    String date = String.format(
        java.util.Locale.ROOT,
        "%04d-%02d-%02d",
        localNow.getYear(),
        localNow.getMonthValue(),
        localNow.getDayOfMonth());
    String day = dayName(localNow.getDayOfWeek(), language);
    // Name the "next available day" concretely (skipping closed days when operating hours are set);
    // identity = tomorrow when no schedule, so this only sharpens the previously-vague phrase.
    LocalDate nextAvailDate = bot.nextOpenDay(localNow.toLocalDate().plusDays(1));
    String nextAvail = dayName(nextAvailDate.getDayOfWeek(), language) + " " + isoDate(nextAvailDate);
    // Pay-first bots sell the daily menu through the batch system; catalog extras live outside
    // it and the owner takes their orders at any hour — the cutoff must not block them.
    String extrasNote = !bot.batchPrepayEnabled() ? ""
        : "en".equals(language)
            ? " SCOPE: this cutoff covers ONLY the daily-menu rations. Catalog EXTRAS (products "
                + "outside the daily menu) can be ordered and PAID at ANY time — never refuse or "
                + "postpone an extras purchase because of the cutoff."
            : " ÁMBITO: este cierre cubre SOLO las raciones del menú del día. Los EXTRAS del "
                + "catálogo (productos fuera del menú del día) se pueden pedir y PAGAR en "
                + "CUALQUIER momento — nunca rechaces ni aplaces una compra de extras por el "
                + "cierre.";

    if ("en".equals(language)) {
      String head = "DELIVERY CUTOFF RULE (NON-NEGOTIABLE). Today is " + day + ", " + date
          + "; current local time " + nowStr + ". The cutoff for SAME-DAY delivery orders is "
          + cutoff + ".";
      if (past) {
        return head + " Today's cutoff HAS ALREADY PASSED. Under NO circumstances may you offer, "
            + "promise, confirm, or imply delivery for TODAY — not even if the customer insists or "
            + "asks explicitly. The earliest possible delivery is the next available day (" + nextAvail
            + "). Take orders for that day or any future open day the customer requests, never for "
            + "today. If the customer asks for today, apologize and offer " + nextAvail + " instead."
            + extrasNote;
      }
      return head + " Same-day orders are still open, but remind the customer the cutoff is "
          + cutoff + "; after that time the earliest delivery is the next available day (" + nextAvail
          + "). Never promise delivery for today once it is past " + cutoff + "." + extrasNote;
    }

    String head = "REGLA DE CIERRE DE ENTREGA (NO NEGOCIABLE). Hoy es " + day + ", " + date
        + "; hora local actual " + nowStr + ". La hora de cierre para pedidos con entrega EL MISMO "
        + "DÍA es las " + cutoff + ".";
    if (past) {
      return head + " El cierre de HOY YA PASÓ. Bajo NINGUNA circunstancia ofrezcas, prometas, "
          + "confirmes ni insinúes una entrega para HOY — ni aunque el cliente insista o lo pida de "
          + "forma explícita. La entrega más temprana posible es el próximo día disponible (" + nextAvail
          + "). Acepta pedidos para ese día o cualquier día futuro de apertura que pida el cliente, "
          + "nunca para hoy. Si el cliente pide para hoy, discúlpate y ofrécele " + nextAvail + "."
          + extrasNote;
    }
    return head + " Todavía puedes aceptar pedidos para hoy, pero recuérdale al cliente que el "
        + "cierre es a las " + cutoff + "; pasada esa hora, la entrega más temprana será el próximo "
        + "día disponible (" + nextAvail + "). Nunca prometas entrega para hoy después de las "
        + cutoff + "." + extrasNote;
  }

  private static String dayName(DayOfWeek day, String language) {
    if ("en".equals(language)) {
      return day.name().charAt(0) + day.name().substring(1).toLowerCase(Locale.ROOT);
    }
    return switch (day) {
      case MONDAY -> "lunes";
      case TUESDAY -> "martes";
      case WEDNESDAY -> "miércoles";
      case THURSDAY -> "jueves";
      case FRIDAY -> "viernes";
      case SATURDAY -> "sábado";
      case SUNDAY -> "domingo";
    };
  }

  /** What the model is told when it tries to take money during a closure. Phrased as an
   *  instruction, not an error, so the assistant relays it in its own voice instead of surfacing a
   *  failure to the customer. */
  private static String vacationToolRefusal(Bot bot) {
    String back = vacationReturnDate(bot);
    return "The business is on vacation until " + back + " — do NOT take payment and do NOT "
        + "send a payment link. Tell the customer warmly that you are closed until " + back
        + ", note what they want, and offer to follow up when you reopen.";
  }

  /** What the customer is told directly when they try to pledge/order via a deterministic
   *  (non-LLM) path — the bare-quantity reply and the pledge button tap both call
   *  {@link RegisterDailyOrderPledgeUseCase#register} themselves, bypassing the LLM tool layer
   *  entirely, so {@link #vacationToolRefusal} (written for the model) can't cover them. */
  private static String vacationCustomerReply(Bot bot) {
    return BotMessages.vacationClosed(bot.language(), vacationReturnDate(bot));
  }

  /** Prepends {@link #vacationCustomerReply} to a deterministic (non-LLM) reply while a closure is
   *  active, leaving it untouched otherwise. */
  private static String withClosureNotice(Bot bot, String reply, Instant now) {
    return bot.onVacationAt(now) ? vacationCustomerReply(bot) + "\n\n" + reply : reply;
  }

  private static String vacationReturnDate(Bot bot) {
    return bot.vacation().map(w -> w.returnDate().toString()).orElse("");
  }

  private static Integer intArg(Map<String, Object> args, String key) {
    if (args == null) return null;
    Object v = args.get(key);
    if (v instanceof Number n) return n.intValue();
    if (v instanceof String s && !s.isBlank()) {
      try { return Integer.parseInt(s.trim()); } catch (NumberFormatException ex) { return null; }
    }
    return null;
  }

  /** Reads a string-array tool arg. Returns {@code fallback} when the key is absent or not an
   *  array; an explicitly passed array — even an empty one — replaces the saved list. */
  private static List<String> stringListArg(
      Map<String, Object> args, String key, List<String> fallback) {
    if (args == null || !args.containsKey(key)) return fallback;
    Object v = args.get(key);
    if (!(v instanceof List<?> list)) return fallback;
    List<String> out = new ArrayList<>(list.size());
    for (Object item : list) {
      if (item != null) out.add(item.toString());
    }
    return out;
  }

  @SuppressWarnings("unchecked")
  @Override
  public ToolResult handleCreateOrderCheckout(Bot bot, Conversation conversation, ToolCall tc) {
    // Vacation hard-gate: the prompt directive tells the model not to charge, but a customer who
    // insists can talk a model past a prompt rule — and this one moves money for an order nobody
    // can deliver. Refuse in code.
    if (bot.onVacationAt(clock.now())) {
      return new ToolResult(tc.name(), vacationToolRefusal(bot));
    }
    // Classic (pay-at-delivery) batch pre-order bots never take online payment: orders are
    // pledges, paid at delivery once the kitchen is confirmed. Hard-gate here so the model can't
    // bypass the minimum via a Stripe link even if it ignores the prompt directive. Pay-first
    // bots DO take online payment — rations via record_pledge (which mints its own checkout),
    // extra catalog items via this tool.
    if (bot.batchPreorderEnabled() && !bot.batchPrepayEnabled()) {
      return new ToolResult(
          tc.name(),
          "This bot uses pre-order PLEDGES, not online checkout. Do NOT create a payment link. "
              + "Instead call record_pledge with the number of rations the customer wants; payment "
              + "is arranged at delivery once the kitchen reaches its minimum and is confirmed.");
    }
    Object itemsRaw = tc.args() == null ? null : tc.args().get("items");
    if (!(itemsRaw instanceof List<?> rawList) || rawList.isEmpty()) {
      return new ToolResult(tc.name(), "Error: items must be a non-empty array");
    }
    List<CreateOrderCheckoutUseCase.Item> items = new ArrayList<>(rawList.size());
    for (Object raw : rawList) {
      if (!(raw instanceof Map<?, ?> map)) continue;
      String retailerId = stringArg((Map<String, Object>) map, "retailer_id");
      Object qty = map.get("quantity");
      long quantity = qty instanceof Number n ? n.longValue() : 0L;
      if (retailerId == null || retailerId.isBlank() || quantity <= 0) continue;
      items.add(new CreateOrderCheckoutUseCase.Item(retailerId, quantity));
    }
    if (items.isEmpty()) {
      return new ToolResult(tc.name(), "Error: every item needs retailer_id + positive quantity");
    }
    Optional<String> url =
        createOrderCheckout.create(
            new CreateOrderCheckoutUseCase.Command(bot.id(), conversation.id(), items));
    if (url.isPresent()) {
      String feeNote = bot.batchPrepayDeliveryFeeMinor()
          .map(fee -> " On the payment page the customer chooses pickup (free) or home delivery "
              + "(+" + String.format(java.util.Locale.ROOT, "%.2f €", fee / 100.0)
              + ") — mention this choice; do not add the fee yourself when quoting.")
          .orElse("");
      return new ToolResult(tc.name(),
          "Payment link created — send it to the customer VERBATIM: " + url.get() + "." + feeNote);
    }
    // Diagnose the empty result so the LLM gets a useful message instead of a generic failure.
    // The most common cause once stock tracking is enabled is "requested qty > stock"; check
    // that first so the model can negotiate with the customer ("we only have N left, want N?").
    // Resolved against the same Meta catalog cache the checkout itself reads from.
    List<String> skus = items.stream().map(CreateOrderCheckoutUseCase.Item::retailerId).toList();
    Map<String, CatalogProduct> products = catalogProducts.byRetailerId(bot.id(), skus);
    StringBuilder shortages = new StringBuilder();
    for (CreateOrderCheckoutUseCase.Item item : items) {
      CatalogProduct p = products.get(item.retailerId());
      if (p == null) continue;
      int available = !p.available() ? 0 : (p.inventory() == null ? Integer.MAX_VALUE : p.inventory());
      if (available < item.quantity()) {
        if (shortages.length() > 0) shortages.append("; ");
        shortages.append(p.name()).append(": requested ").append(item.quantity()).append(", available ").append(available);
      }
    }
    if (shortages.length() > 0) {
      return new ToolResult(
          tc.name(),
          "Out of stock — order was NOT placed, NO payment URL exists. Do NOT say \"confirmed\", "
              + "do NOT send any URL (not even one from earlier in this conversation). "
              + "Apologise to the customer, tell them exactly what's available, and offer to "
              + "adjust the order. Shortages: " + shortages + ".");
    }
    return new ToolResult(
        tc.name(),
        "Error: checkout could not be created (item not sold by this bot, or Stripe Connect is "
            + "not linked). Order was NOT placed, NO payment URL exists. Do NOT confirm, do NOT "
            + "send any URL (not even one from earlier in this conversation). Apologise and "
            + "suggest the customer try again later.");
  }

  /** Finalises a non-Stripe order (cash/transfer) so the referral loop closes: it records the
   *  customer's referral discount as applied, completes any pending referral and rewards the
   *  referrer. Safe to call for any confirmed order — it is a no-op when the customer has no
   *  pending referral. Card orders close via the Stripe webhook instead, so the model is told to
   *  use this only when payment is settled off Stripe. Sends NO message itself — the LLM's reply
   *  carries the confirmation to the customer. */
  private ToolResult handleConfirmOrder(Bot bot, Conversation conversation, ToolCall tc) {
    // Pay-first bots take NO off-Stripe settlement — every order must be paid through the payment
    // link (e.g. Bizum) before delivery, and the Stripe webhook closes the loop. Hard-gate so the
    // model can't "finalise" an unpaid order as cash/transfer.
    if (bot.batchPrepayEnabled()) {
      return new ToolResult(
          tc.name(),
          "REFUSED: this business only accepts prepayment through the payment link (Bizum). "
              + "There is NO cash, card-at-delivery or bank-transfer settlement, so confirm_order "
              + "must not be used. The order finalises automatically when the customer completes "
              + "the payment link. Tell the customer their order is only confirmed once they pay "
              + "the link.");
    }
    markReferralOrderCompleted.onOrderCompleted(bot.id(), conversation.id(), clock.now());
    return new ToolResult(
        tc.name(),
        "Order recorded as finalised. If the customer was using a referral discount it is now "
            + "marked as used, and any referrer reward has been issued. Confirm the order to the "
            + "customer in the bot's voice, restating the final amount to pay.");
  }

  /** Hands the customer their personal referral share link so they can invite friends toward the
   *  campaign reward. Auto-assigns a random, non-guessable code the first time (codes are otherwise
   *  owner-assigned). The link targets the BUSINESS number with "Vengo invitado por &lt;CODE&gt;";
   *  the customer's own number never appears. */
  private ToolResult handleGetReferralLink(Bot bot, Conversation conversation, ToolCall tc) {
    com.expressai.domain.valuetype.ReferralCampaignSettings settings = bot.referralCampaign();
    if (!settings.enabled()) {
      return new ToolResult(tc.name(),
          "Error: the referral programme is not active for this bot. Apologise briefly.");
    }
    Instant now = clock.now();
    String code = conversation.referralCode().orElse(null);
    if (code == null) {
      String generated = ids.newId();
      code = generated.substring(Math.max(0, generated.length() - 8)).toUpperCase(Locale.ROOT);
      conversation.assignReferralCode(code, now);
      conversations.save(conversation);
    }
    String businessNumber = bot.whatsappNumber().orElse(null);
    if (businessNumber == null || businessNumber.isBlank()) {
      return new ToolResult(tc.name(),
          "The bot's own WhatsApp number isn't known yet so the full link can't be built. Tell the "
              + "customer their referral code is " + code + " and that you'll send the full link soon.");
    }
    String link = buildReferralShareLink(businessNumber, code);
    String reward = settings.milestoneRewardLabel() == null || settings.milestoneRewardLabel().isBlank()
        ? "the referral reward" : settings.milestoneRewardLabel();
    return new ToolResult(tc.name(),
        "The customer's personal referral link is: " + link + " — relay it VERBATIM. Reward: "
            + reward + ". To win it, " + settings.reminderMilestoneSize() + " friends they invite "
            + "must turn on the daily-menu reminder (no purchase needed). Explain this in the bot's "
            + "voice and invite them to share the link.");
  }

  /** Hands this thread to the owner: pauses the bot and traces the reason, closing the gap opened
   *  on 2026-08-05 when the personality started promising "Marta will take over" with nothing to
   *  back that promise. Mutates the SAME in-memory {@code conversation} the rest of {@code ingest}
   *  is about to save (see {@link #ingest}'s final {@code conversations.save(conversation)}) —
   *  routing this through {@link RequestHumanHandoffUseCase} instead, which re-fetches its own copy
   *  and saves it independently, would let that later save silently overwrite the pause with the
   *  stale in-memory state. {@link RequestHumanHandoffService#applyHandoff} is the single place
   *  the actual mutation lives, shared with the voice handoff endpoint's own repository-backed
   *  path, so the two can't drift apart. */
  private ToolResult handleRequestHumanHandoff(Bot bot, Conversation conversation, ToolCall tc) {
    String reason = stringArg(tc.args(), "reason");
    if (reason.isBlank()) {
      return new ToolResult(tc.name(), "Error: reason must not be blank.");
    }
    RequestHumanHandoffService.applyHandoff(conversation, reason, "WHATSAPP", ids, clock.now());
    conversations.save(conversation);
    // The pause is committed above; the owner alert is best-effort on top of it.
    ownerAlerts.recordHandoff(bot, conversation, reason, clock.now());
    return new ToolResult(tc.name(),
        "The conversation has been handed to the business owner and the bot is now paused on "
            + "this thread. Tell the customer, in your own voice, that a person will take over "
            + "and reply here — do NOT promise a phone call, and do NOT mention email.");
  }

  /** wa.me deep link to the BUSINESS number, pre-filled with "Vengo invitado por CODE". */
  private static String buildReferralShareLink(String businessNumber, String code) {
    String digits = businessNumber.replaceAll("\\D", "");
    String message = "¡Hola! Quiero mi descuento. Vengo invitado por " + code;
    String encoded = java.net.URLEncoder.encode(message, java.nio.charset.StandardCharsets.UTF_8)
        .replace("+", "%20");
    return "https://wa.me/" + digits + "?text=" + encoded;
  }

  /** Records a conversational pledge (so a chat order counts toward the day's X/N) and returns the
   *  running tally for the model to relay. Sends NO message itself — the LLM's reply carries the
   *  tally to the customer. Only meaningful when the bot runs batch pre-orders. */
  @Override
  public ToolResult handleRecordPledge(Bot bot, Conversation conversation, ToolCall tc) {
    // Vacation hard-gate: the prompt directive tells the model not to charge, but a customer who
    // insists can talk a model past a prompt rule — and this one moves money for an order nobody
    // can deliver. Refuse in code.
    if (bot.onVacationAt(clock.now())) {
      return new ToolResult(tc.name(), vacationToolRefusal(bot));
    }
    if (!bot.batchPreorderEnabled()) {
      return new ToolResult(tc.name(), "Error: this bot does not run batch pre-orders.");
    }
    Object qtyRaw = tc.args() == null ? null : tc.args().get("rations");
    int rations = qtyRaw instanceof Number n ? n.intValue() : 0;
    if (rations < 1) {
      return new ToolResult(tc.name(), "Error: rations must be a positive integer.");
    }
    RegisterDailyOrderPledgeUseCase.PledgeResult r = registerPledge.recordPledge(
        new RegisterDailyOrderPledgeUseCase.Command(bot, conversation, rations, clock.now()));
    String tally = r.totalRations() + "/" + r.minRations();
    if (r.prepayRequired()) {
      if (r.paymentLinkFailed()) {
        return new ToolResult(
            tc.name(),
            "Pledge noted: " + rations + " ration(s) for " + r.serviceDate() + ", but the payment "
                + "link could NOT be generated. The order is NOT confirmed — this business only "
                + "accepts prepayment by Bizum and does not deliver unpaid orders. Apologise and "
                + "ask the customer to try again in a few minutes. Do NOT invent a link, do NOT "
                + "say the order is confirmed.");
      }
      if (r.paymentUrl() == null) {
        return new ToolResult(
            tc.name(),
            "This customer already has " + rations + " paid ration(s) for " + r.serviceDate()
                + " — nothing more to pay. Paid tally: " + tally + ". Tell them their order is "
                + "already paid and confirmed.");
      }
      String amount = String.format(java.util.Locale.ROOT, "%.2f €",
          (r.amountDueMinor() == null ? 0 : r.amountDueMinor()) / 100.0);
      String feeNote = bot.batchPrepayDeliveryFeeMinor()
          .map(fee -> " That total is for PICKUP; on the payment page the customer chooses "
              + "pickup (free) or home delivery (+"
              + String.format(java.util.Locale.ROOT, "%.2f €", fee / 100.0)
              + ") — mention this choice.")
          .orElse("");
      return new ToolResult(
          tc.name(),
          "Pledge recorded: " + rations + " ration(s) for " + r.serviceDate() + ". PAYMENT "
              + "REQUIRED FIRST: this business only accepts Bizum, paid in advance — no cash, no "
              + "card, no transfer — and unpaid orders are NOT delivered. Send the customer this "
              + "payment link VERBATIM (total " + amount + "): " + r.paymentUrl() + "." + feeNote
              + " Also remind them that on the payment page they just enter their phone number "
              + "(the one linked to Bizum) to pay."
              + " Their order only counts toward the kitchen (paid tally now " + tally
              + ") and is only confirmed once the payment completes; they'll get an automatic "
              + "confirmation message here when it does.");
    }
    if (r.kitchenOpen()) {
      return new ToolResult(
          tc.name(),
          "Pledge recorded: " + rations + " ration(s). The day's tally is now " + tally + " for "
              + r.serviceDate() + " — the minimum is reached and the kitchen is CONFIRMED. Tell the "
              + "customer their pledge is in and the kitchen is confirmed; payment is at delivery.");
    }
    int remaining = Math.max(0, r.minRations() - r.totalRations());
    return new ToolResult(
        tc.name(),
        "Pledge recorded: " + rations + " ration(s). The day's tally is now " + tally + " for "
            + r.serviceDate() + " — " + remaining + " more ration(s) needed to open the kitchen. "
            + "Tell the customer their pledge is in and how many more are needed; no payment yet.");
  }

  /** True when the bot's owner currently has an active (non-deauthorized) Stripe Connect link.
   *  Used to gate catalog advertising — the checkout tool would refuse every call without it,
   *  no point teasing the model. */
  @Override
  public boolean isStripeReady(Bot bot) {
    return stripeAccounts.findByUserId(bot.ownerId()).map(StripeConnectedAccount::isActive).orElse(false);
  }

  /** Lists the bot's catalog products for the LLM, from the Meta product cache. Caller ensures
   *  Stripe is connected. Out-of-stock products are filtered out so the LLM never offers what the
   *  customer cannot buy. {@code id} is the Meta retailer id — the key checkout and WhatsApp
   *  native orders both use. */
  @Override
  public List<SellableOption> loadSellableOptions(Bot bot) {
    List<SellableOption> out = new ArrayList<>();
    for (CatalogProduct p : catalogProducts.productsFor(bot.id())) {
      if (!p.available()) continue;
      out.add(new SellableOption(p.retailerId(), p.name(), p.description(), p.currency(), p.amountMinor(), p.inventory()));
    }
    return out;
  }

  private ToolResult handleCheckCalendar(Optional<Integration> calendarIntegration, ToolCall tc) {
    if (calendarIntegration.isEmpty()) {
      return new ToolResult(tc.name(), "Google Calendar integration is not enabled");
    }
    Integration cal = calendarIntegration.get();
    String date = stringArg(tc.args(), "date");
    List<CalendarEvent> events = calendar.listEvents(
        accessToken(cal), CalendarGateway.calendarIdOf(cal), LocalDate.parse(date));
    return new ToolResult(tc.name(), events.toString());
  }

  private ToolResult handleCreateEvent(
      Bot bot, Optional<Integration> calendarIntegration, ToolCall tc) {
    if (calendarIntegration.isEmpty()) {
      return new ToolResult(tc.name(), "Google Calendar integration is not enabled");
    }
    GuardrailResult check = createEventGuardrail.validate(bot,
        new CreateEventGuardrail.CreateEventArgs(
            stringArg(tc.args(), "title"),
            stringArg(tc.args(), "date"),
            stringArg(tc.args(), "startTime"),
            stringArg(tc.args(), "endTime")));
    if (!check.allowed()) {
      return new ToolResult(tc.name(), "Blocked by guardrail: " + check.reason());
    }
    Integration cal = calendarIntegration.get();
    CalendarEvent event = calendar.createEvent(
        accessToken(cal), CalendarGateway.calendarIdOf(cal), new NewEvent(
        stringArg(tc.args(), "title"),
        LocalDate.parse(stringArg(tc.args(), "date")),
        stringArg(tc.args(), "startTime"),
        stringArg(tc.args(), "endTime"),
        zone.getId()));
    return new ToolResult(tc.name(), event.toString());
  }

  private ToolResult handleSendEmail(
      Bot bot, Optional<Integration> emailIntegration, ToolCall tc) {
    if (emailIntegration.isEmpty()) {
      return new ToolResult(tc.name(), "Email integration is not enabled");
    }
    GuardrailResult check = sendEmailGuardrail.validate(bot,
        new SendEmailGuardrail.SendEmailArgs(
            stringArg(tc.args(), "to"),
            stringArg(tc.args(), "subject"),
            stringArg(tc.args(), "body")));
    if (!check.allowed()) {
      return new ToolResult(tc.name(), "Blocked by guardrail: " + check.reason());
    }
    sendBotEmail(
        emailIntegration.get(),
        Email.of(stringArg(tc.args(), "to")),
        stringArg(tc.args(), "subject"),
        stringArg(tc.args(), "body"));
    return new ToolResult(tc.name(), "Email sent successfully");
  }

  /** Replies to the survey command with the published interactive Flow — either the bot's own
   *  (Surveys automation) or the platform-global legacy one; the caller picks which. */
  private IngestResult handleSurveyCommand(
      Bot bot, IngestCommand command, Conversation conversation, String text, Instant now,
      String flowId, String ctaText, String headerText, String bodyText, String screen) {
    conversation.appendUserMessage(MessageId.of(ids.newId()), text, now);
    String flowToken = "survey:" + conversation.id().value();
    whatsapp.sendFlow(
        command.phoneNumberId(),
        command.remoteJid(),
        new FlowMessage(flowId, flowToken, ctaText, headerText, bodyText, null, screen));
    conversation.appendAssistantMessage(MessageId.of(ids.newId()), "[Encuesta enviada]", now);
    conversations.save(conversation);
    return IngestResult.REPLIED;
  }

  /** Captures a completed survey (nfm_reply): traces the answers, emails them to the bot's
   *  notification address, and thanks the customer. */
  private IngestResult handleSurveyResponse(
      Bot bot, IngestCommand command, Conversation conversation, Instant now) {
    String summary = command.flowResponse();
    conversation.appendUserMessage(
        MessageId.of(ids.newId()), "[Respuesta de encuesta]\n" + summary, now);
    emailSurveyResponse(bot, conversation, summary);
    String thanks = "¡Gracias por completar la encuesta! 🙌 Tu opinión nos ayuda muchísimo.";
    whatsapp.sendText(command.phoneNumberId(), command.remoteJid(), thanks);
    conversation.appendAssistantMessage(MessageId.of(ids.newId()), thanks, now);
    conversations.save(conversation);
    return IngestResult.REPLIED;
  }

  private void emailSurveyResponse(Bot bot, Conversation conversation, String summary) {
    Optional<Integration> email = emailIntegration(integrations.findByBotId(bot.id()));
    if (email.isEmpty() || bot.notificationEmail().isEmpty()) {
      return;
    }
    Email recipient = bot.notificationEmail().orElseThrow();
    String body = "Nueva respuesta de la encuesta por WhatsApp\n\n"
        + "Cliente: " + conversation.jid().value() + "\n\n"
        + summary + "\n";
    try {
      // Sending can fail — the Gmail OAuth grant may have been revoked (invalid_grant), or the SMTP
      // server may reject the login. Keep the customer's thank-you flowing in that case.
      sendBotEmail(email.get(), recipient, "Nueva respuesta de encuesta (WhatsApp)", body);
    } catch (RuntimeException ex) {
      // Swallow: email is best-effort; the survey is already captured in the conversation.
    }
  }

  private void maybeSendOrderConfirmationEmail(
      Bot bot,
      Optional<Integration> emailIntegration,
      Conversation conversation,
      String userText,
      String reply) {
    if (emailIntegration.isEmpty() || bot.notificationEmail().isEmpty()) {
      return;
    }
    if (!isOrderConfirmationReply(conversation, reply)) {
      return;
    }

    Email recipient = bot.notificationEmail().orElseThrow();
    String body = buildOrderConfirmationEmailBody(conversation, userText, reply);
    try {
      // Sending can fail — the Gmail OAuth grant may have been revoked (invalid_grant), or the SMTP
      // server may reject the login. Keep the WhatsApp reply flowing in that case.
      sendBotEmail(emailIntegration.get(), recipient, "Pedido confirmado por WhatsApp", body);
    } catch (RuntimeException ex) {
      // Swallow: email is best-effort; the bot must still reply to the customer.
    }
  }

  private boolean isOrderConfirmationReply(Conversation conversation, String reply) {
    if (catalogOrderFlow.currentCart(conversation).isEmpty() || reply == null || reply.isBlank()) {
      return false;
    }
    String normalized = normalizeText(reply);
    return normalized.contains("pedido confirmado")
        || normalized.contains("pedido esta confirmado")
        || normalized.contains("tu pedido esta confirmado");
  }

  private String buildOrderConfirmationEmailBody(
      Conversation conversation, String userText, String reply) {
    StringBuilder body = new StringBuilder("Pedido confirmado por WhatsApp\n\n");
    body.append("Cliente: ").append(conversation.jid().value()).append('\n');
    body.append("Mensaje del cliente: ").append(userText).append("\n\n");

    List<CatalogOrderFlow.CartItem> items = catalogOrderFlow.currentCart(conversation);
    if (!items.isEmpty()) {
      body.append("Carrito:\n");
      for (CatalogOrderFlow.CartItem item : items) {
        body.append("- ").append(item.title()).append(" x").append(item.quantity()).append('\n');
      }
      body.append('\n');
    }

    body.append("Respuesta del asistente:\n").append(reply).append('\n');
    return body.toString();
  }

  private static String normalizeText(String value) {
    return Normalizer.normalize(value, Normalizer.Form.NFD)
        .replaceAll("\\p{M}+", "")
        .toLowerCase(Locale.ROOT)
        .trim();
  }

  private String accessToken(Integration integration) {
    return new GoogleAccessTokens(integrations, googleOAuthClient, clock).accessToken(integration);
  }

  private static String stringArg(Map<String, Object> args, String key) {
    Object v = args.get(key);
    return v == null ? "" : v.toString();
  }
}
