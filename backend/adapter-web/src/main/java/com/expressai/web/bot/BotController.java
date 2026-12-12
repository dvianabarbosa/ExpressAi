package com.expressai.web.bot;

import com.expressai.application.port.in.ChooseCalendarUseCase;
import com.expressai.application.port.in.ConfigureBatchPreorderUseCase;
import com.expressai.application.port.in.ConfigureReferralCampaignUseCase;
import com.expressai.application.port.in.ConfigureDailyReminderUseCase;
import com.expressai.application.port.in.ConfigureOperatingHoursUseCase;
import com.expressai.application.port.in.ConfigureOrderCutoffUseCase;
import com.expressai.application.port.in.ConfigureVoiceCallsUseCase;
import com.expressai.application.port.in.ProvisionVoicemailUseCase;
import com.expressai.application.port.in.CreateBotUseCase;
import com.expressai.application.port.in.DecideDailyBatchUseCase;
import com.expressai.application.port.in.DeleteBotUseCase;
import com.expressai.application.port.in.GetBatchPreorderStatusUseCase;
import com.expressai.application.port.in.GetBotMetricsUseCase;
import com.expressai.application.port.in.ManageDailyManualOrdersUseCase;
import com.expressai.application.port.in.RefreshWebsiteKnowledgeUseCase;
import com.expressai.application.port.in.SendContactBroadcastUseCase;
import com.expressai.application.port.in.SyncBotAvatarUseCase;
import com.expressai.application.port.in.UpdateBotSettingsUseCase;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.application.port.out.IntegrationRepository;
import com.expressai.application.port.out.MailReaderGateway;
import com.expressai.application.port.out.SmtpMailGateway;
import com.expressai.application.port.out.WhatsappTemplateGateway;
import com.expressai.application.service.DetectEmailRepliesService;
import com.expressai.application.service.support.GoogleTools;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Integration;
import com.expressai.domain.entity.Integration.SmtpCredentials;
import com.expressai.domain.entity.Integration.SmtpSecurity;
import com.expressai.domain.enums.AssistantPetColor;
import com.expressai.domain.enums.AssistantPetGlasses;
import com.expressai.domain.enums.AssistantPetHair;
import com.expressai.domain.enums.AssistantPetHairColor;
import com.expressai.domain.enums.IntegrationType;
import com.expressai.domain.exception.BotNotFoundException;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.IntegrationId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.BrandColors;
import com.expressai.domain.valuetype.BusinessProfile;
import com.expressai.domain.valuetype.E164Phone;
import com.expressai.domain.valuetype.Email;
import com.expressai.domain.valuetype.PetLook;
import com.expressai.web.bot.BotDtos.BotResponse;
import com.expressai.web.bot.BotDtos.CalendarSummaryResponse;
import com.expressai.web.bot.BotDtos.ChooseCalendarRequest;
import com.expressai.web.bot.BotDtos.CreateBotRequest;
import com.expressai.web.bot.BotDtos.BatchPreorderRequest;
import com.expressai.web.bot.BotDtos.ReferralCampaignRequest;
import com.expressai.domain.valuetype.ReferralCampaignSettings;
import com.expressai.web.bot.BotDtos.DailyReminderRequest;
import com.expressai.web.bot.BotDtos.ImapEnableRequest;
import com.expressai.web.bot.BotDtos.IntegrationResponse;
import com.expressai.web.bot.BotDtos.IntegrationToggleRequest;
import com.expressai.web.bot.BotDtos.SmtpConnectRequest;
import com.expressai.web.bot.BotDtos.OperatingHoursRequest;
import com.expressai.web.bot.BotDtos.OrderCutoffRequest;
import com.expressai.web.bot.BotDtos.UpdateBotRequest;
import com.expressai.web.bot.BotDtos.VoiceCallsRequest;
import com.expressai.web.security.CurrentUser;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/bots")
public class BotController {

  private static final Logger log = LoggerFactory.getLogger(BotController.class);

  private final CreateBotUseCase createBotUseCase;
  private final UpdateBotSettingsUseCase updateBotUseCase;
  private final DeleteBotUseCase deleteBotUseCase;
  private final ConfigureDailyReminderUseCase configureDailyReminderUseCase;
  private final ConfigureOrderCutoffUseCase configureOrderCutoffUseCase;
  private final ConfigureBatchPreorderUseCase configureBatchPreorderUseCase;
  private final ConfigureReferralCampaignUseCase configureReferralCampaignUseCase;
  private final ConfigureOperatingHoursUseCase configureOperatingHoursUseCase;
  private final ConfigureVoiceCallsUseCase configureVoiceCallsUseCase;
  private final ProvisionVoicemailUseCase provisionVoicemailUseCase;
  private final GetBatchPreorderStatusUseCase batchPreorderStatusUseCase;
  private final DecideDailyBatchUseCase decideDailyBatchUseCase;
  private final ManageDailyManualOrdersUseCase manualOrdersUseCase;
  private final SendContactBroadcastUseCase contactBroadcastUseCase;
  private final SyncBotAvatarUseCase syncBotAvatarUseCase;
  private final GetBotMetricsUseCase getBotMetricsUseCase;
  private final RefreshWebsiteKnowledgeUseCase refreshWebsiteKnowledge;
  private final ChooseCalendarUseCase chooseCalendar;
  private final BotRepository bots;
  private final ConversationRepository conversations;
  private final IntegrationRepository integrations;
  private final SmtpMailGateway smtpMail;
  private final MailReaderGateway mailReader;
  private final WhatsappTemplateGateway templates;
  private final IdGenerator ids;

  public BotController(
      CreateBotUseCase createBotUseCase,
      UpdateBotSettingsUseCase updateBotUseCase,
      DeleteBotUseCase deleteBotUseCase,
      ConfigureDailyReminderUseCase configureDailyReminderUseCase,
      ConfigureOrderCutoffUseCase configureOrderCutoffUseCase,
      ConfigureBatchPreorderUseCase configureBatchPreorderUseCase,
      ConfigureOperatingHoursUseCase configureOperatingHoursUseCase,
      ConfigureReferralCampaignUseCase configureReferralCampaignUseCase,
      ConfigureVoiceCallsUseCase configureVoiceCallsUseCase,
      ProvisionVoicemailUseCase provisionVoicemailUseCase,
      GetBatchPreorderStatusUseCase batchPreorderStatusUseCase,
      DecideDailyBatchUseCase decideDailyBatchUseCase,
      ManageDailyManualOrdersUseCase manualOrdersUseCase,
      SendContactBroadcastUseCase contactBroadcastUseCase,
      SyncBotAvatarUseCase syncBotAvatarUseCase,
      GetBotMetricsUseCase getBotMetricsUseCase,
      RefreshWebsiteKnowledgeUseCase refreshWebsiteKnowledge,
      ChooseCalendarUseCase chooseCalendar,
      BotRepository bots,
      ConversationRepository conversations,
      IntegrationRepository integrations,
      SmtpMailGateway smtpMail,
      MailReaderGateway mailReader,
      WhatsappTemplateGateway templates,
      IdGenerator ids) {
    this.createBotUseCase = createBotUseCase;
    this.updateBotUseCase = updateBotUseCase;
    this.deleteBotUseCase = deleteBotUseCase;
    this.configureDailyReminderUseCase = configureDailyReminderUseCase;
    this.configureOrderCutoffUseCase = configureOrderCutoffUseCase;
    this.configureBatchPreorderUseCase = configureBatchPreorderUseCase;
    this.configureOperatingHoursUseCase = configureOperatingHoursUseCase;
    this.configureReferralCampaignUseCase = configureReferralCampaignUseCase;
    this.configureVoiceCallsUseCase = configureVoiceCallsUseCase;
    this.provisionVoicemailUseCase = provisionVoicemailUseCase;
    this.batchPreorderStatusUseCase = batchPreorderStatusUseCase;
    this.decideDailyBatchUseCase = decideDailyBatchUseCase;
    this.manualOrdersUseCase = manualOrdersUseCase;
    this.contactBroadcastUseCase = contactBroadcastUseCase;
    this.syncBotAvatarUseCase = syncBotAvatarUseCase;
    this.getBotMetricsUseCase = getBotMetricsUseCase;
    this.refreshWebsiteKnowledge = refreshWebsiteKnowledge;
    this.chooseCalendar = chooseCalendar;
    this.bots = bots;
    this.conversations = conversations;
    this.integrations = integrations;
    this.smtpMail = smtpMail;
    this.mailReader = mailReader;
    this.templates = templates;
    this.ids = ids;
  }

  @GetMapping
  public List<BotResponse> listBots(@CurrentUser UserId userId) {
    List<Bot> owned = bots.findByOwner(userId);
    List<BotId> botIds = owned.stream().map(Bot::id).toList();
    Map<BotId, Integer> unread = conversations.countOwnerUnread(botIds);
    Set<BotId> started = conversations.findBotsWithStartedOwnerThread(botIds);
    return owned.stream()
        .map(bot -> BotResponse.from(bot, unread.getOrDefault(bot.id(), 0),
            started.contains(bot.id())))
        .toList();
  }

  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  public BotResponse createBot(
      @CurrentUser UserId userId, @Valid @RequestBody CreateBotRequest request) {
    // Creates a draft bot (name/personality only). The owner then connects their existing WhatsApp
    // Business number via Coexistence onboarding (POST /api/whatsapp/coexistence/onboard), which
    // attaches the phone_number_id and flips the bot to CONNECTED.
    Bot bot = createBotUseCase.createDraft(
        new CreateBotUseCase.DraftCommand(
            userId, request.name(), request.personality(), request.avatarUrl(),
            lookOrNull(request.avatarMascot(), request.avatarHair(), request.avatarHairColor(),
                request.avatarGlasses())));
    return BotResponse.from(bot);
  }

  /** Literal segment outranks the {id} mapping in Spring's pattern comparison. */
  @GetMapping("/metrics")
  public List<BotDtos.BotMetricsResponse> botMetrics(@CurrentUser UserId userId) {
    return getBotMetricsUseCase.forOwner(userId).stream()
        .map(BotDtos.BotMetricsResponse::from)
        .toList();
  }

  @GetMapping("/{id}")
  public BotResponse getBot(@CurrentUser UserId userId, @PathVariable("id") String id) {
    Bot bot = ownedBot(userId, id);
    return BotResponse.from(
        bot, conversations.countOwnerUnread(List.of(bot.id())).getOrDefault(bot.id(), 0),
        conversations.findBotsWithStartedOwnerThread(List.of(bot.id())).contains(bot.id()),
        GoogleTools.of(integrations.findByBotId(bot.id())));
  }

  @PutMapping("/{id}")
  public BotResponse updateBot(
      @CurrentUser UserId userId,
      @PathVariable("id") String id,
      @RequestBody UpdateBotRequest request) {
    return updateBot(userId, BotId.of(id), request);
  }

  @PutMapping("/whatsapp/{phoneNumberId}")
  public BotResponse updateBotByWhatsappPhoneNumberId(
      @CurrentUser UserId userId,
      @PathVariable("phoneNumberId") String phoneNumberId,
      @RequestBody UpdateBotRequest request) {
    Bot bot = bots.findByWhatsappPhoneNumberId(phoneNumberId)
        .orElseThrow(() -> new BotNotFoundException(BotId.of(phoneNumberId)));
    return updateBot(userId, bot.id(), request);
  }

  /** Blank/absent {@code mascot} = no pet in this request; an unknown id is a 400
   *  (IllegalArgumentException). The accessories are read as the whole look beside the colour
   *  (absent = none), and are refused without it rather than silently ignored; a hairstyle
   *  without a hair colour, or the reverse, is refused by {@link PetLook} itself. */
  private static PetLook lookOrNull(
      String mascot, String hair, String hairColor, String glasses) {
    if (mascot == null || mascot.isBlank()) {
      if (!isBlank(hair) || !isBlank(hairColor) || !isBlank(glasses)) {
        throw new IllegalArgumentException(
            "avatarHair, avatarHairColor and avatarGlasses need avatarMascot");
      }
      return null;
    }
    return new PetLook(
        AssistantPetColor.fromId(mascot),
        isBlank(hair) ? null : AssistantPetHair.fromId(hair),
        isBlank(hairColor) ? null : AssistantPetHairColor.fromId(hairColor),
        isBlank(glasses) ? null : AssistantPetGlasses.fromId(glasses));
  }

  private BotResponse updateBot(UserId userId, BotId botId, UpdateBotRequest request) {
    UpdateBotSettingsUseCase.Command command =
        new UpdateBotSettingsUseCase.Command(userId, botId);
    if (request.name() != null) command.name(request.name());
    if (request.personality() != null) command.personality(request.personality());
    if (request.avatarUrl() != null) {
      if (request.avatarUrl().isBlank()) command.clearAvatarUrl();
      else command.avatarUrl(request.avatarUrl());
    }
    PetLook pet = lookOrNull(request.avatarMascot(), request.avatarHair(),
        request.avatarHairColor(), request.avatarGlasses());
    if (pet != null) command.avatarPet(pet);
    applyBrandColors(request, command);
    if (request.replyMode() != null) command.replyMode(request.replyMode());
    if (request.whitelistNumbers() != null) {
      command.whitelistNumbers(request.whitelistNumbers().stream().map(E164Phone::of).toList());
    }
    if (request.dailyMessageLimit() != null) {
      if (request.dailyMessageLimit() <= 0) command.clearDailyMessageLimit();
      else command.dailyMessageLimit(request.dailyMessageLimit());
    }
    if (request.language() != null) command.language(request.language());
    if (request.timezone() != null) command.timezone(request.timezone());
    if (request.notificationEmail() != null) {
      if (request.notificationEmail().isBlank()) command.clearNotificationEmail();
      else command.notificationEmail(Email.of(request.notificationEmail()));
    }
    if (request.emailAllowlist() != null) {
      command.emailAllowlist(request.emailAllowlist().stream().map(Email::of).toList());
    }
    if (request.whatsappBusinessAccountId() != null) {
      if (request.whatsappBusinessAccountId().isBlank()) command.clearWhatsappBusinessAccountId();
      else command.whatsappBusinessAccountId(request.whatsappBusinessAccountId());
    }
    if (request.category() != null && !request.category().isBlank()) {
      command.category(com.expressai.domain.enums.BotCategory.fromString(request.category()));
    }
    if (hasBusinessField(request)) {
      Bot current = bots.findById(botId).orElseThrow(() -> new BotNotFoundException(botId));
      current.assertOwnedBy(userId);
      command.businessProfile(mergeBusinessProfile(current.businessProfile(), request));
    }
    Bot updated = updateBotUseCase.update(command);
    return BotResponse.from(updated);
  }

  @PostMapping("/{id}/avatar/import-whatsapp")
  public BotResponse importAvatarFromWhatsapp(
      @CurrentUser UserId userId, @PathVariable("id") String id) {
    Bot bot = syncBotAvatarUseCase.importFromWhatsapp(
        new SyncBotAvatarUseCase.Command(userId, BotId.of(id)));
    return BotResponse.from(bot);
  }

  @PostMapping("/{id}/avatar/push-whatsapp")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void pushAvatarToWhatsapp(@CurrentUser UserId userId, @PathVariable("id") String id) {
    syncBotAvatarUseCase.pushToWhatsapp(new SyncBotAvatarUseCase.Command(userId, BotId.of(id)));
  }

  /** Re-reads the business website into the knowledge brief. 409 without a website (the
   *  domain's IllegalStateException maps there). Returns immediately with status PENDING; the
   *  fetch runs on its own executor and the dashboard polls GET until it lands. */
  @PostMapping("/{id}/business/website/refresh")
  public BotResponse refreshWebsiteKnowledge(
      @CurrentUser UserId userId, @PathVariable("id") String id) {
    return BotResponse.from(refreshWebsiteKnowledge.refresh(userId, BotId.of(id)));
  }

  @PutMapping("/{id}/daily-reminder")
  public BotResponse configureDailyReminder(
      @CurrentUser UserId userId,
      @PathVariable("id") String id,
      @RequestBody DailyReminderRequest request) {
    Bot updated = configureDailyReminderUseCase.configure(
        new ConfigureDailyReminderUseCase.Command(
            userId,
            BotId.of(id),
            request.enabled(),
            request.timezone(),
            request.instruction(),
            request.templateName(),
            request.templateLanguage(),
            request.templateParams(),
            request.feedUrl(),
            BotDtos.toWeeklyValues(request.weeklyValues()),
            BotDtos.toDateOverrides(request.dateOverrides()),
            BotDtos.toWeeklyValuePrices(request.weeklyValues()),
            BotDtos.toDateOverridePrices(request.dateOverrides())));
    return BotResponse.from(updated);
  }

  @PutMapping("/{id}/order-cutoff")
  public BotResponse configureOrderCutoff(
      @CurrentUser UserId userId,
      @PathVariable("id") String id,
      @RequestBody OrderCutoffRequest request) {
    Bot updated = configureOrderCutoffUseCase.configure(
        new ConfigureOrderCutoffUseCase.Command(
            userId,
            BotId.of(id),
            request.enabled(),
            request.hour(),
            request.minute(),
            request.timezone()));
    return BotResponse.from(updated);
  }

  @PutMapping("/{id}/operating-hours")
  public BotResponse configureOperatingHours(
      @CurrentUser UserId userId,
      @PathVariable("id") String id,
      @RequestBody OperatingHoursRequest request) {
    Bot updated = configureOperatingHoursUseCase.configure(
        new ConfigureOperatingHoursUseCase.Command(
            userId,
            BotId.of(id),
            request.enabled(),
            request.timezone(),
            BotDtos.toSchedule(request.days())));
    return BotResponse.from(updated);
  }

  @PutMapping("/{id}/batch-preorder")
  public BotResponse configureBatchPreorder(
      @CurrentUser UserId userId,
      @PathVariable("id") String id,
      @RequestBody BatchPreorderRequest request) {
    Bot updated = configureBatchPreorderUseCase.configure(
        new ConfigureBatchPreorderUseCase.Command(
            userId,
            BotId.of(id),
            request.enabled(),
            request.minRations(),
            request.prepayEnabled(),
            request.prepayPriceMinor(),
            request.prepayDeliveryFeeMinor(),
            request.checkoutPaymentMethods()));
    return BotResponse.from(updated);
  }

  @PutMapping("/{id}/referral-campaign")
  public BotResponse configureReferralCampaign(
      @CurrentUser UserId userId,
      @PathVariable("id") String id,
      @RequestBody ReferralCampaignRequest request) {
    ReferralCampaignSettings settings = new ReferralCampaignSettings(
        request.enabled(),
        request.refereeDiscountPercent(),
        request.referrerRewardPercent(),
        request.referrerRewardCapPerMonth(),
        request.maxNewReferralsPerDay(),
        request.referrerRewardTemplate(),
        request.reminderMilestoneEnabled(),
        request.reminderMilestoneSize(),
        request.milestoneRewardLabel(),
        request.milestoneRequiredPhonePrefix(),
        request.milestoneRewardTemplate());
    Bot updated = configureReferralCampaignUseCase.configure(
        new ConfigureReferralCampaignUseCase.Command(userId, BotId.of(id), settings));
    return BotResponse.from(updated);
  }

  /** Requires {@link Bot#CAPABILITY_VOICE_CALLS}; a bot without it gets a 403 from
   *  {@code Bot.configureVoiceCalls}, surfaced by the global {@code CapabilityNotProvisionedException}
   *  handler — same shape as every other capability-gated automation. */
  @PutMapping("/{id}/voice-calls")
  public BotResponse configureVoiceCalls(
      @CurrentUser UserId userId,
      @PathVariable("id") String id,
      @RequestBody VoiceCallsRequest request) {
    Bot updated = configureVoiceCallsUseCase.configure(
        new ConfigureVoiceCallsUseCase.Command(
            userId, BotId.of(id), BotDtos.toVoiceCallSettings(request)));
    return BotResponse.from(updated);
  }

  /** Re-provisions Meta voicemail on the bot's number (a FAILED row, or a Meta-side reset).
   *  Returns immediately with {@code voicemailStatus PENDING}; the run happens on its own
   *  executor and the voice panel polls GET until it lands. Same 403 as the settings PUT
   *  without {@link Bot#CAPABILITY_VOICE_CALLS}. */
  @PostMapping("/{id}/voice-calls/voicemail/reapply")
  public BotResponse reapplyVoicemail(@CurrentUser UserId userId, @PathVariable("id") String id) {
    return BotResponse.from(provisionVoicemailUseCase.reapply(userId, BotId.of(id)));
  }

  /** Live batch pre-order tally for the day currently taking orders — what the dashboard shows so
   *  the owner can see how close they are to opening the kitchen. */
  @GetMapping("/{id}/batch-preorder/status")
  public BotDtos.BatchPreorderStatusResponse batchPreorderStatus(
      @CurrentUser UserId userId, @PathVariable("id") String id) {
    GetBatchPreorderStatusUseCase.Status status = batchPreorderStatusUseCase.get(
        new GetBatchPreorderStatusUseCase.Command(userId, BotId.of(id)));
    return BotDtos.BatchPreorderStatusResponse.from(status);
  }

  /** Owner verdict on a pay-first day that missed the minimum with paid orders: cook anyway
   *  (keep the money) or cancel (refund every completed prepayment via Stripe). Customers are
   *  messaged the outcome here — never before. */
  @PostMapping("/{id}/batch-preorder/decision")
  public BotDtos.BatchDecisionResponse decideBatch(
      @CurrentUser UserId userId,
      @PathVariable("id") String id,
      @RequestBody BotDtos.BatchDecisionRequest request) {
    if (request.serviceDate() == null) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "serviceDate is required");
    }
    try {
      DecideDailyBatchUseCase.Result result = decideDailyBatchUseCase.decide(
          new DecideDailyBatchUseCase.Command(
              userId, BotId.of(id), request.serviceDate(), request.cook()));
      return new BotDtos.BatchDecisionResponse(
          result.cooked(), result.notified(), result.refundsIssued(), result.refundsFailed());
    } catch (IllegalStateException ex) {
      // No settled batch / no pending decision — surface as a conflict the UI can show.
      throw new ResponseStatusException(HttpStatus.CONFLICT, ex.getMessage());
    }
  }

  /** Offline (in-person/phone) orders the owner records by hand for the current delivery day —
   *  they count toward the same X/N tally customers see. */
  @GetMapping("/{id}/batch-preorder/manual-orders")
  public List<BotDtos.ManualOrderResponse> listManualOrders(
      @CurrentUser UserId userId, @PathVariable("id") String id) {
    return manualOrdersUseCase
        .listForCurrentDay(new ManageDailyManualOrdersUseCase.ListCommand(userId, BotId.of(id)))
        .stream()
        .map(BotDtos.ManualOrderResponse::from)
        .toList();
  }

  @PostMapping("/{id}/batch-preorder/manual-orders")
  public BotDtos.ManualOrderResponse addManualOrder(
      @CurrentUser UserId userId,
      @PathVariable("id") String id,
      @RequestBody BotDtos.ManualOrderRequest request) {
    int rations = request.rations() == null ? 0 : request.rations();
    return BotDtos.ManualOrderResponse.from(manualOrdersUseCase.add(
        new ManageDailyManualOrdersUseCase.AddCommand(userId, BotId.of(id), rations, request.note())));
  }

  @DeleteMapping("/{id}/batch-preorder/manual-orders/{orderId}")
  public ResponseEntity<Void> deleteManualOrder(
      @CurrentUser UserId userId,
      @PathVariable("id") String id,
      @PathVariable("orderId") String orderId) {
    manualOrdersUseCase.delete(new ManageDailyManualOrdersUseCase.DeleteCommand(
        userId, BotId.of(id), com.expressai.domain.id.DailyManualOrderId.of(orderId)));
    return ResponseEntity.noContent().build();
  }

  /** On-demand broadcast of the bot's configured template to ALL its contacts, sent through the app
   *  so each message is recorded in the conversation and delivery-tracked. */
  @PostMapping("/{id}/broadcast")
  public BotDtos.BroadcastResultResponse broadcastToContacts(
      @CurrentUser UserId userId, @PathVariable("id") String id) {
    SendContactBroadcastUseCase.Result result = contactBroadcastUseCase.run(
        new SendContactBroadcastUseCase.Command(userId, BotId.of(id)));
    return new BotDtos.BroadcastResultResponse(result.totalContacts(), result.sent());
  }

  /** Returns how many of this bot's conversations have opted in to receive proactive daily
   *  reminders. Used by the settings UI to show "N customers subscribed". */
  @GetMapping("/{id}/daily-reminder/subscribers")
  public BotDtos.DailyReminderSubscribersResponse listDailyReminderSubscribers(
      @CurrentUser UserId userId, @PathVariable("id") String id) {
    ownedBot(userId, id);
    int count = conversations.findOptedInForDailyReminder(BotId.of(id)).size();
    return new BotDtos.DailyReminderSubscribersResponse(count);
  }

  @DeleteMapping("/{id}")
  public ResponseEntity<Void> deleteBot(@CurrentUser UserId userId, @PathVariable("id") String id) {
    deleteBotUseCase.delete(new DeleteBotUseCase.Command(userId, BotId.of(id)));
    return ResponseEntity.noContent().build();
  }

  @GetMapping("/{id}/integrations")
  public List<IntegrationResponse> listIntegrations(
      @CurrentUser UserId userId, @PathVariable("id") String id) {
    ownedBot(userId, id);
    return integrations.findByBotId(BotId.of(id)).stream()
        .map(IntegrationResponse::from).toList();
  }

  @PutMapping("/{id}/integrations")
  public IntegrationResponse toggleIntegration(
      @CurrentUser UserId userId,
      @PathVariable("id") String id,
      @RequestBody IntegrationToggleRequest request) {
    ownedBot(userId, id);
    if (request.enabled()) {
      throw new IllegalArgumentException("Use the OAuth connect flow to enable integrations");
    }
    Integration integration = integrations.findByBotIdAndType(BotId.of(id), request.type())
        .orElseThrow(() -> new IllegalArgumentException("integration not found"));
    integration.disconnect();
    return IntegrationResponse.from(integrations.save(integration));
  }

  /**
   * Connects a generic SMTP account (send-only) — the non-OAuth alternative to Gmail. Credentials
   * are verified against the server before being persisted, so a bad host/port/password fails fast
   * with a 400 instead of silently breaking the bot's email sending.
   */
  @PutMapping("/{id}/integrations/smtp")
  public IntegrationResponse connectSmtp(
      @CurrentUser UserId userId,
      @PathVariable("id") String id,
      @Valid @RequestBody SmtpConnectRequest request) {
    Bot bot = ownedBot(userId, id);

    Email from = Email.of(
        request.fromAddress() != null && !request.fromAddress().isBlank()
            ? request.fromAddress() : request.username());
    SmtpSecurity security;
    try {
      security = SmtpSecurity.valueOf(request.security().toUpperCase(java.util.Locale.ROOT));
    } catch (IllegalArgumentException e) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
          "security must be one of NONE, STARTTLS, SSL");
    }

    SmtpCredentials credentials;
    try {
      credentials = new SmtpCredentials(
          request.host(), request.port(), request.username(), request.password(), from, security);
    } catch (IllegalArgumentException e) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
    }

    try {
      smtpMail.verifyConnection(credentials);
    } catch (SmtpMailGateway.SmtpSendException e) {
      String cause = rootCause(e);
      log.warn("SMTP verify failed for bot {} ({}:{} {}): {}", id, credentials.host(),
          credentials.port(), credentials.security(), cause);
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
          "Could not connect to the SMTP server. Check the host, port, security and credentials."
              + " (" + cause + ")");
    }

    Integration.ImapEndpoint imapEndpoint = null;
    if (request.imapHost() != null || request.imapPort() != null || request.imapSecurity() != null) {
      if (request.imapHost() == null || request.imapHost().isBlank()
          || request.imapPort() == null || request.imapSecurity() == null) {
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
            "imapHost, imapPort and imapSecurity must be set together");
      }
      SmtpSecurity imapSecurity;
      try {
        imapSecurity = SmtpSecurity.valueOf(request.imapSecurity().toUpperCase(java.util.Locale.ROOT));
      } catch (IllegalArgumentException e) {
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
            "imapSecurity must be one of NONE, STARTTLS, SSL");
      }
      imapEndpoint = new Integration.ImapEndpoint(request.imapHost(), request.imapPort(), imapSecurity);
      try {
        mailReader.verifyConnection(new Integration.ImapCredentials(
            imapEndpoint.host(), imapEndpoint.port(), imapEndpoint.security(),
            request.username(), request.password()));
      } catch (MailReaderGateway.MailReadException e) {
        String cause = rootCause(e);
        log.warn("IMAP verify failed for bot {} ({}:{} {}): {}", id, imapEndpoint.host(),
            imapEndpoint.port(), imapEndpoint.security(), cause);
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
            "Could not connect to the IMAP server. Check the IMAP host, port and security "
                + "— the username and password are shared with SMTP, which verified fine."
                + " (" + cause + ")");
      }
    }

    Integration integration =
        integrations.findByBotIdAndType(BotId.of(id), IntegrationType.SMTP)
            .orElseGet(() -> Integration.placeholder(
                IntegrationId.of(ids.newId()), BotId.of(id), IntegrationType.SMTP));
    integration.connectSmtp(credentials);
    if (imapEndpoint != null) {
      integration.enableImap(imapEndpoint);
    }
    IntegrationResponse response = IntegrationResponse.from(integrations.save(integration));
    if (imapEndpoint != null) {
      provisionReplyAlertTemplate(bot);
    }
    return response;
  }

  /** Turns on inbox reading for the bot's connected app-password account without re-entering
   *  credentials: the IMAP leg is verified with the stored username/password, then persisted. */
  @PutMapping("/{id}/integrations/smtp/imap")
  public IntegrationResponse enableImap(
      @CurrentUser UserId userId,
      @PathVariable("id") String id,
      @Valid @RequestBody ImapEnableRequest request) {
    Bot bot = ownedBot(userId, id);
    Integration integration = integrations.findByBotIdAndType(BotId.of(id), IntegrationType.SMTP)
        .filter(i -> i.isEnabled() && i.smtpCredentials().isPresent())
        .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST,
            "Connect an email account with an app password first"));
    SmtpSecurity imapSecurity;
    try {
      imapSecurity = SmtpSecurity.valueOf(request.imapSecurity().toUpperCase(java.util.Locale.ROOT));
    } catch (IllegalArgumentException e) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
          "imapSecurity must be one of NONE, STARTTLS, SSL");
    }
    Integration.ImapEndpoint endpoint;
    try {
      endpoint = new Integration.ImapEndpoint(request.imapHost(), request.imapPort(), imapSecurity);
    } catch (IllegalArgumentException e) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
    }
    SmtpCredentials smtp = integration.smtpCredentials().get();
    try {
      mailReader.verifyConnection(new Integration.ImapCredentials(
          endpoint.host(), endpoint.port(), endpoint.security(), smtp.username(), smtp.password()));
    } catch (MailReaderGateway.MailReadException e) {
      String cause = rootCause(e);
      log.warn("IMAP enable verify failed for bot {} ({}:{} {}): {}", id, endpoint.host(),
          endpoint.port(), endpoint.security(), cause);
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
          "Could not connect to the IMAP server. Check the IMAP host, port and security "
              + "— the username and password are the ones already saved for sending."
              + " (" + cause + ")");
    }
    integration.enableImap(endpoint);
    IntegrationResponse response = IntegrationResponse.from(integrations.save(integration));
    provisionReplyAlertTemplate(bot);
    return response;
  }

  /** Turns inbox reading off; sending keeps working. */
  @DeleteMapping("/{id}/integrations/smtp/imap")
  public IntegrationResponse disableImap(
      @CurrentUser UserId userId, @PathVariable("id") String id) {
    ownedBot(userId, id);
    Integration integration = integrations.findByBotIdAndType(BotId.of(id), IntegrationType.SMTP)
        .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST,
            "No email account is connected"));
    integration.disableImap();
    return IntegrationResponse.from(integrations.save(integration));
  }

  // ── Google Calendar picker (2026-09-05) ───────────────────────────────────────────────────

  /** The calendars the connected Google account can write to. 400 while not connected. */
  @GetMapping("/{id}/integrations/google-calendar/calendars")
  public List<CalendarSummaryResponse> listGoogleCalendars(
      @CurrentUser UserId userId, @PathVariable("id") String id) {
    return chooseCalendar.listWritableCalendars(userId, BotId.of(id)).stream()
        .map(CalendarSummaryResponse::from).toList();
  }

  /** Points the bot at one calendar; the id is re-validated against the account's writable list
   *  by the use case, so a stale or forged id is a 400, never a silent write elsewhere. */
  @PutMapping("/{id}/integrations/google-calendar/calendar")
  public IntegrationResponse chooseGoogleCalendar(
      @CurrentUser UserId userId,
      @PathVariable("id") String id,
      @Valid @RequestBody ChooseCalendarRequest request) {
    return IntegrationResponse.from(
        chooseCalendar.chooseCalendar(userId, BotId.of(id), request.calendarId()));
  }

  /** Best-effort: provisioning the WhatsApp alert template must never fail the IMAP connect it
   *  rides on. Failed replies fall back to the free-form send within the 24h service window, and
   *  the outside-window path stays held until an approved template exists (see
   *  {@link DetectEmailRepliesService}), so a missing/unapproved template degrades delivery rather
   *  than losing it outright. */
  private void provisionReplyAlertTemplate(Bot bot) {
    try {
      String wabaId = bot.whatsappBusinessAccountId().orElse(null);
      if (wabaId == null) {
        return;
      }
      String language = bot.language() != null
          && bot.language().toLowerCase(java.util.Locale.ROOT).startsWith("en") ? "en" : "es";
      // Must match on name AND language: DetectEmailRepliesService.templateApproved requires
      // both, so a bot switching es -> en (or vice versa) needs its own per-language template row
      // provisioned — matching on name alone made this a no-op forever after the first language's
      // template existed, and the new language never got created.
      boolean exists = templates.listTemplates(wabaId).stream()
          .anyMatch(t -> DetectEmailRepliesService.OWNER_REPLY_ALERT_TEMPLATE.equals(t.name())
              && language.equals(t.language()));
      if (exists) {
        return;
      }
      String body = language.equals("en")
          ? "📬 {{1}} replied to an email your assistant sent: \"{{2}}\". Message me and I'll "
              + "read it to you."
          : "📬 {{1}} ha respondido a un email de tu asistente: \"{{2}}\". Escríbeme y te la leo.";
      templates.createTemplate(new WhatsappTemplateGateway.CreateTemplateCommand(
          wabaId, DetectEmailRepliesService.OWNER_REPLY_ALERT_TEMPLATE, language,
          WhatsappTemplateGateway.TemplateCategory.UTILITY,
          List.of(WhatsappTemplateGateway.Component.body(body,
              List.of("proveedor@example.com", "Re: Pedido")))));
    } catch (RuntimeException ex) {
      log.warn("could not provision reply-alert template for bot {}", bot.id(), ex);
    }
  }

  /** The deepest cause's message of a mail verify failure — "Read timed out" (wrong
   *  port/security pairing or blocked egress), "535 Authentication Credentials Invalid", an SSL
   *  handshake error… This is what the owner needs to read, and what the generic wrapper used to
   *  hide: a 400 with no detail sent a real support case (2026-09-01) into guesswork. JavaMail's
   *  messages carry the server's reply, never the credentials. */
  private static String rootCause(Throwable e) {
    Throwable t = e;
    while (t.getCause() != null && t.getCause() != t) {
      t = t.getCause();
    }
    String message = t.getMessage();
    if (message == null || message.isBlank()) {
      message = t.getClass().getSimpleName();
    }
    return message.replaceAll("\\s+", " ").strip();
  }

  private Bot ownedBot(UserId userId, String id) {
    Bot bot = bots.findById(BotId.of(id)).orElseThrow(() -> new BotNotFoundException(BotId.of(id)));
    bot.assertOwnedBy(userId);
    return bot;
  }

  /** All three brand colours set together, or all blank to clear; a partial trio is refused —
   *  the artboards derive their remaining tones from the full trio, so half a palette can only
   *  render broken. Hex-shape validation lives in {@link BrandColors}. */
  private static void applyBrandColors(
      UpdateBotRequest request, UpdateBotSettingsUseCase.Command command) {
    String bg = request.brandBackground();
    String text = request.brandText();
    String accent = request.brandAccent();
    if (bg == null && text == null && accent == null) {
      return; // untouched
    }
    boolean allBlank = isBlank(bg) && isBlank(text) && isBlank(accent);
    if (allBlank) {
      command.clearBrandColors();
      return;
    }
    if (isBlank(bg) || isBlank(text) || isBlank(accent)) {
      throw new IllegalArgumentException(
          "brand colours must be set together (background, text, accent) or all cleared");
    }
    command.brandColors(BrandColors.of(bg, text, accent));
  }

  private static boolean isBlank(String v) {
    return v == null || v.isBlank();
  }

  static boolean hasBusinessField(UpdateBotRequest r) {
    return r.businessWebsite() != null || r.businessDescription() != null
        || r.businessStreet() != null || r.businessCity() != null
        || r.businessPostalCode() != null || r.businessPhone() != null
        || r.businessInstagram() != null || r.businessMapsUrl() != null;
  }

  /** Absent field → keep current; "" → clear; value → set. Validation is the record's. */
  static BusinessProfile mergeBusinessProfile(BusinessProfile current, UpdateBotRequest r) {
    return new BusinessProfile(
        pick(r.businessWebsite(), current.website()),
        pick(r.businessDescription(), current.description()),
        pick(r.businessStreet(), current.street()),
        pick(r.businessCity(), current.city()),
        pick(r.businessPostalCode(), current.postalCode()),
        pick(r.businessPhone(), current.phone()),
        pick(r.businessInstagram(), current.instagram()),
        pick(r.businessMapsUrl(), current.mapsUrl()));
  }

  private static String pick(String requested, String current) {
    if (requested == null) return current;
    return requested.isBlank() ? null : requested;
  }
}
