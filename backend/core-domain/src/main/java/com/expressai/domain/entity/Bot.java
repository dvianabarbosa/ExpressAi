package com.expressai.domain.entity;

import com.expressai.domain.enums.AssistantPetColor;
import com.expressai.domain.enums.BotCategory;
import com.expressai.domain.enums.BotStatus;
import com.expressai.domain.enums.OwnerAlertScope;
import com.expressai.domain.enums.ReplyMode;
import com.expressai.domain.exception.BotOwnershipException;
import com.expressai.domain.exception.CapabilityNotProvisionedException;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.DayHours;
import com.expressai.domain.valuetype.BrandColors;
import com.expressai.domain.valuetype.BusinessProfile;
import com.expressai.domain.valuetype.E164Phone;
import com.expressai.domain.valuetype.Email;
import com.expressai.domain.valuetype.PetLook;
import com.expressai.domain.valuetype.ReferralCampaignSettings;
import com.expressai.domain.valuetype.SurveySettings;
import com.expressai.domain.valuetype.VacationWindow;
import com.expressai.domain.valuetype.VoiceCallSettings;
import com.expressai.domain.valuetype.VoicemailAnnouncement;
import com.expressai.domain.valuetype.VoicemailProvisioning;
import com.expressai.domain.valuetype.WebsiteKnowledge;
import java.time.DateTimeException;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.zone.ZoneRulesException;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * The conversational agent owned by a {@link User}. Mirrors the {@code Bot} model in the MVP
 * Prisma schema, but exposes business operations rather than raw setters.
 */
public final class Bot {

  private static final Set<String> SUPPORTED_LANGUAGES = Set.of("es", "en");

  /** The zone a bot is born in. The product sells to Spanish businesses, so a bot whose owner
   *  never opens a timezone field must still read "10:00" as Madrid time, not UTC. */
  public static final String DEFAULT_TIMEZONE = "Europe/Madrid";

  private final BotId id;
  private final UserId ownerId;
  private String name;
  private String personality;
  private String avatarUrl;
  /** The pet's whole look (colour, hair, hair colour, glasses; V126 + V131, spec
   *  assistant-appearance) when the avatar is the ExpressAi pet, else null. When set,
   *  {@link #avatarUrl} holds a JPEG render of that pet so every image consumer (WhatsApp profile
   *  push, {@code <img>}) keeps working; the dashboard draws the pet live from this field instead.
   *  Pet or photo, never both: {@link #changeAvatar} clears the whole look. */
  private PetLook avatarLook;
  /** The supervisor's two emails to the owner (openspec change assistant-supervisor). */
  private boolean supervisorBriefEmail = true;
  private boolean supervisorUrgentEmail = true;
  /** Owner-configured colours for generated creatives (Instagram Lab); null = use the presets. */
  private BrandColors brandColors;
  private String whatsappPhoneNumberId;
  private String whatsappNumber;
  private String whatsappRegisterPin;
  private String whatsappBusinessAccountId;
  /** True when this bot's number was onboarded in Meta "Coexistence" mode: the owner keeps using
   *  the WhatsApp Business mobile app on the same number while the bot operates over the Cloud API.
   *  Coexistence numbers are registered for the Cloud API by the Embedded Signup device-link, so
   *  they must NOT go through the 2FA-PIN {@code /register} flow (see {@code assignWhatsappRegisterPin}
   *  and the registration runner) — doing so would fight the phone app. */
  private boolean coexistence;
  /** Opt-in, one-way phone -> platform agenda sync (spec 2026-09-09-muted-contacts). Only
   *  meaningful while {@link #coexistence} is true; cleared with it on disconnect. Kept out of
   *  {@link #rehydrate}'s signature like the other later-added fields. */
  private boolean phoneContactsSync;
  /** Inbound WhatsApp is relayed to webhooks only: no AI, command or button handling. */
  private boolean inboundRelayOnly;
  /** When the last {@code smb_app_state_sync} batch was applied; null = never. */
  private Instant phoneContactsSyncedAt;
  private BotStatus status;
  private ReplyMode replyMode;
  private final List<E164Phone> whitelist = new ArrayList<>();
  private Integer dailyMessageLimit;
  private String language;
  /** The business clock (V104). Every feature-specific zone (daily reminder, order cutoff,
   *  operating hours, vacation) overrides it for its own feature; every zone chain ends here,
   *  never in UTC. Never null. */
  private String timezone;
  /** Owner-edited business facts (V105). Never null; {@link BusinessProfile#EMPTY} by default. */
  private BusinessProfile businessProfile = BusinessProfile.EMPTY;
  /** The website brief and its fetch state (V105). {@link WebsiteKnowledge#NONE} without a
   *  website. Changes only through the website transitions below. */
  private WebsiteKnowledge websiteKnowledge = WebsiteKnowledge.NONE;
  private Email notificationEmail;
  // Per-bot admin WhatsApp number (V100): set only through the code + email-confirmation
  // handshake, never typed. Admin routing on THIS bot alone keys off it.
  private String adminPhone;
  private Instant adminPhoneVerifiedAt;
  private final List<Email> emailAllowlist = new ArrayList<>();
  private boolean dailyReminderEnabled;
  private String dailyReminderTimezone;
  private String dailyReminderInstruction;
  private String dailyReminderTemplateName;
  private String dailyReminderTemplateLanguage;
  private final List<String> dailyReminderTemplateParams = new ArrayList<>();
  private String dailyReminderFeedUrl;
  /** Weekly values resolving the {@link #TEMPLATE_PARAM_FEED} slot from a fixed weekday rotation, so
   *  the owner sets it once instead of editing a feed every day. Each present weekday maps to that
   *  day's value (e.g. MONDAY → "Strogonoff"); absent weekdays have no value. Resolved in the
   *  bot's reminder timezone. Takes precedence over {@link #dailyReminderFeedUrl} when it yields a
   *  value for the day; see {@link #dailyReminderValueFor}. */
  private final Map<DayOfWeek, String> dailyReminderWeeklyValues = new EnumMap<>(DayOfWeek.class);
  /** Per-date overrides of the weekly values (specials/holidays): a calendar date maps to that day's
   *  value, winning over {@link #dailyReminderWeeklyValues} for that exact date only. */
  private final Map<LocalDate, String> dailyReminderDateOverrides = new LinkedHashMap<>();
  /** Optional per-weekday ración price (EUR cents) for the pay-first batch flow, letting each day's
   *  dish carry its own price instead of one flat {@link #batchPrepayPriceMinor}. A weekday with no
   *  entry falls back to the flat price; see {@link #rationPriceFor}. */
  private final Map<DayOfWeek, Long> dailyReminderWeeklyPriceMinor = new EnumMap<>(DayOfWeek.class);
  /** Per-date price overrides (specials), winning over {@link #dailyReminderWeeklyPriceMinor} for
   *  that exact date — the price sibling of {@link #dailyReminderDateOverrides}. */
  private final Map<LocalDate, Long> dailyReminderDatePriceOverrides = new LinkedHashMap<>();
  private boolean orderCutoffEnabled;
  private Integer orderCutoffHour;
  private Integer orderCutoffMinute;
  private String orderCutoffTimezone;
  private boolean batchPreorderEnabled;
  private int batchMinRations = DEFAULT_BATCH_MIN_RATIONS;
  /** When true, a batch pre-order pledge must be PAID online (Stripe Checkout) before it counts
   *  toward the day's tally and before it is delivered — the pay-first model. Requires
   *  {@link #batchPrepayPriceMinor}. */
  private boolean batchPrepayEnabled;
  /** Price of one ración in minor units (EUR cents) charged at pledge time when
   *  {@link #batchPrepayEnabled}. The menu rotates daily but the ración price is fixed. */
  private Long batchPrepayPriceMinor;
  /** Optional per-ORDER home-delivery fee in minor units (EUR cents). When set, the prepay
   *  checkout offers two shipping choices — pickup (free) and home delivery (this fee) — and the
   *  customer picks one on the Stripe page. Null = no choice offered, nothing added. */
  private Long batchPrepayDeliveryFeeMinor;
  /** Street address customers pick their order up at (e.g. "Calle Alicante, 18"). Included in
   *  the payment confirmation when the customer chose pickup on the Stripe page. Null = the
   *  confirmation names no address. */
  private String batchPickupAddress;
  /** Stripe payment method types every Checkout Session of this bot is restricted to (e.g.
   *  ["bizum"]). Empty = Stripe dashboard defaults. Lets a bot accept exactly one rail (for
   *  example Bizum only — no cards, no cash). */
  private final List<String> checkoutPaymentMethods = new ArrayList<>();
  /** Weekly operating schedule. When {@link #operatingHoursEnabled} is false the bot is treated as
   *  open every day at all hours (the default — no restriction). When enabled, only the weekdays
   *  present in this map are open, each for its single {@link DayHours} window; absent days are
   *  closed. Times are interpreted in {@link #operatingHoursTimezone}. */
  private boolean operatingHoursEnabled;
  private String operatingHoursTimezone;
  private final Map<DayOfWeek, DayHours> operatingHours = new EnumMap<>(DayOfWeek.class);
  /** Temporary closure (owner-set). While {@link #vacationEnabled}, {@link #nextOpenDay} and
   *  {@link #isOpenAt} treat every day inside {@link #vacation}'s window as closed, so every
   *  existing consumer of "when can we serve" shifts with it automatically. {@code vacation} is
   *  null when never configured or when disabled. */
  private boolean vacationEnabled;
  private VacationWindow vacation;
  /** Owner conversation alerts (spec 2026-09-01-owner-conversation-alerts). On by default —
   *  inert until the bot has a verified admin phone and an OWNER_ADMIN thread. */
  private boolean ownerAlertsEnabled = true;
  private OwnerAlertScope ownerAlertsScope = OwnerAlertScope.ALL;
  /** Per-bot referral marketing campaign config. Defaults to disabled. */
  private ReferralCampaignSettings referralCampaign = ReferralCampaignSettings.disabled();
  /** The bot's WhatsApp Flow surveys (SURVEYS automation), each with its own trigger command.
   *  Empty by default. */
  private final List<SurveySettings> surveys = new ArrayList<>();
  /** Per-bot voice-call configuration (VOICE_CALLS automation). Null until the owner (or the
   *  platform, during onboarding) configures it. */
  private VoiceCallSettings voiceCalls;
  /** Meta {@code calling.voicemail} on this bot's number, as the platform last left it (V111).
   *  {@link VoicemailProvisioning#NONE} until voice calls are first enabled. Changes only through
   *  the voicemail transitions below. */
  private VoicemailProvisioning voicemail = VoicemailProvisioning.NONE;

  /** Appointment reminders (APPOINTMENT_REMINDERS automation): customers book a dated event in
   *  chat (a delivery, a doctor's visit — domain-neutral) and the scheduler texts them
   *  {@link #appointmentReminderLeadHours} hours before it. The template binding mirrors the
   *  daily reminder's: an approved template is the only way to reach a customer outside the
   *  WhatsApp 24-hour window, which is the normal case for a reminder sent a day ahead. */
  private boolean appointmentRemindersEnabled;
  private Integer appointmentReminderLeadHours;
  private String appointmentTemplateName;
  private String appointmentTemplateLanguage;
  private final List<String> appointmentTemplateParams = new ArrayList<>();

  /** Instagram DM channel binding (Business Login). {@code instagramUserId} is the connected
   *  professional account's IG id — the inbound webhook routing key. The access token is a
   *  long-lived (60-day) Instagram User token, stored per bot and refreshed on schedule; see
   *  {@link #refreshInstagramToken}. All null while no account is connected. */
  private String instagramUserId;
  private String instagramUsername;
  private String instagramAccessToken;
  private Instant instagramTokenExpiresAt;
  private Instant instagramConnectedAt;

  /** The bot's vertical / use case — the sharing boundary for automations. Every bot is
   *  categorised; defaults to {@link BotCategory#GENERAL} until assigned. */
  private BotCategory category = BotCategory.GENERAL;
  private final List<String> capabilities = new ArrayList<>();
  private final Instant createdAt;
  private Instant updatedAt;

  /** Default kitchen-unlock threshold (total rations pledged for a delivery day) used until the
   *  owner sets their own. Matches the product's "minimum 10 orders to open the kitchen" rule. */
  public static final int DEFAULT_BATCH_MIN_RATIONS = 10;

  /** Capability that unlocks the food/delivery automations (same-day order cutoff, batch pre-order,
   *  offline orders). Provisioned per bot by the platform — not owner self-serve — so a bot's
   *  Automations panel only shows the features agreed for that use case (e.g. ExpressHR never sees
   *  food options). Capabilities are an open-ended set so new verticals can add their own keys. */
  public static final String CAPABILITY_FOOD_ORDERING = "FOOD_ORDERING";

  /** Capability that unlocks the referral marketing campaign automation. Provisioned per bot by the
   *  platform — like {@link #CAPABILITY_FOOD_ORDERING}, not owner self-serve — so only bots whose
   *  use case warrants a referral programme (e.g. a meal-delivery business) expose the Referral tab; an HR bot
   *  never sees it. Referral config mutations are rejected unless the bot holds this capability. */
  public static final String CAPABILITY_REFERRAL = "REFERRAL";

  /** Capability that unlocks the WhatsApp Flow survey automation. Provisioned per bot by the
   *  platform — like {@link #CAPABILITY_REFERRAL}, not owner self-serve. Generalist (any bot
   *  category may hold it): a restaurant, an HR bot or a shop can all run customer surveys. */
  public static final String CAPABILITY_SURVEYS = "SURVEYS";

  /** Capability that unlocks recurring announcement schedules (the automatic, days-and-time
   *  variant of "send announcement"). Provisioned per bot by the platform — like
   *  {@link #CAPABILITY_SURVEYS}, not owner self-serve. Generalist: any bot category may hold it. */
  public static final String CAPABILITY_SCHEDULED_ANNOUNCEMENTS = "SCHEDULED_ANNOUNCEMENTS";

  /** Capability that unlocks the Instagram DM channel: the owner may connect their Instagram
   *  professional account (Business Login) and the bot then answers Instagram DMs alongside
   *  WhatsApp. Provisioned per bot by the platform — like {@link #CAPABILITY_SURVEYS}, not owner
   *  self-serve. Generalist: any bot category may hold it. */
  public static final String CAPABILITY_INSTAGRAM = "INSTAGRAM";

  /** Instagram Lab: generating and publishing feed posts from the bot's own voice and data.
   *  Separate from {@link #CAPABILITY_INSTAGRAM} (the DM channel) because publishing to a
   *  business's public feed is a different grant from answering its DMs — an owner may well
   *  want one without the other. Provisioned per bot by the platform, like
   *  {@link #CAPABILITY_SURVEYS}, not owner self-serve. Generalist: any bot category may hold
   *  it, but it is inert unless an Instagram account is connected. */
  public static final String CAPABILITY_INSTAGRAM_LAB = "INSTAGRAM_LAB";

  /** Capability that unlocks appointment booking + pre-appointment reminders: the bot may save a
   *  dated customer event in chat (book_appointment tool) and the scheduler texts the customer a
   *  configurable number of hours before it. Provisioned per bot by the platform — like
   *  {@link #CAPABILITY_SURVEYS}, not owner self-serve. Generalist: any bot category may hold it. */
  public static final String CAPABILITY_APPOINTMENTS = "APPOINTMENTS";

  /** Default hours-before-the-event the appointment reminder fires when the owner hasn't picked
   *  a lead time ("text the customer 24 hours before"). */
  public static final int DEFAULT_APPOINTMENT_LEAD_HOURS = 24;

  /** Capability that unlocks the regulated-parking zone check: when the customer shares their
   *  WhatsApp location, the bot answers whether that point is inside a regulated parking area
   *  (zona azul / ORA) with the fee tariff and maximum stay. Provisioned per bot by the platform —
   *  like {@link #CAPABILITY_SURVEYS}, not owner self-serve. Generalist: any bot category may hold
   *  it. */
  public static final String CAPABILITY_PARKING = "PARKING";

  /** Capability that unlocks the weekly meal-planner automation: the bot captures the customer's
   *  meal preferences in chat ({@code save_meal_plan_preferences} tool) and the platform sends a
   *  personalised weekly plan in which exactly one day — the customer's no-cook day — is covered
   *  by the business's own menu. Provisioned per bot by the platform — like
   *  {@link #CAPABILITY_SURVEYS}, not owner self-serve. Fits food-vertical bots, but generalist:
   *  any bot category may hold it. */
  public static final String CAPABILITY_MEAL_PLANNER = "MEAL_PLANNER";

  /** Capability that unlocks third-party integrations: outbound webhook endpoints (signed event
   *  POSTs for orders and customers) and per-bot API keys for the public {@code /api/v1} REST
   *  API. Every bot holds it from creation (V125) — it only reveals the panel; nothing is sent
   *  or accepted until the owner creates an endpoint or a key. */
  public static final String CAPABILITY_INTEGRATIONS = "INTEGRATIONS";

  /** Inbound AI voice calls on the bot's WhatsApp number. Provisioned per bot by the platform —
   *  like {@link #CAPABILITY_SURVEYS}, not owner self-serve. Generalist: any bot category may
   *  hold it. */
  public static final String CAPABILITY_VOICE_CALLS = "VOICE_CALLS";

  /** What the owner's manager can change. */
  public enum Editable { NAME, PERSONALITY, LANGUAGE, TIMEZONE, BUSINESS_PROFILE,
    /** Follows the website, so it needs the same care. */
    WEBSITE_KNOWLEDGE,
    /** Provisioned in the background, so a stale copy must not write it back. */
    VOICEMAIL, ADMIN_PHONE }

  private final java.util.Set<Editable> edited = java.util.EnumSet.noneOf(Editable.class);

  /** Whether this copy, since it was loaded, changed that field. */
  public boolean edited(Editable field) { return edited.contains(field); }

  /** For the persistence layer, once a stored bot has been rebuilt. */
  public void markUnedited() { edited.clear(); }

  private boolean preview;

  /** A detached snapshot for test chat and proposal validation. Copy mutable collections too,
   *  so a validation setter can never alter an aggregate held by the owner turn. */
  public Bot previewCopy() {
    Bot copy = new Bot(id, ownerId, name, personality, createdAt);
    copy.preview = true;
    copy.edited.addAll(edited);
    copy.avatarUrl = avatarUrl;
    copy.avatarLook = avatarLook;
    copy.supervisorBriefEmail = supervisorBriefEmail;
    copy.supervisorUrgentEmail = supervisorUrgentEmail;
    copy.brandColors = brandColors;
    copy.whatsappPhoneNumberId = whatsappPhoneNumberId;
    copy.whatsappNumber = whatsappNumber;
    copy.whatsappRegisterPin = whatsappRegisterPin;
    copy.whatsappBusinessAccountId = whatsappBusinessAccountId;
    copy.coexistence = coexistence;
    copy.phoneContactsSync = phoneContactsSync;
    copy.inboundRelayOnly = inboundRelayOnly;
    copy.phoneContactsSyncedAt = phoneContactsSyncedAt;
    copy.status = status;
    copy.replyMode = replyMode;
    copy.whitelist.addAll(whitelist);
    copy.dailyMessageLimit = dailyMessageLimit;
    copy.language = language;
    copy.timezone = timezone;
    copy.businessProfile = businessProfile;
    copy.websiteKnowledge = websiteKnowledge;
    copy.notificationEmail = notificationEmail;
    copy.adminPhone = adminPhone;
    copy.adminPhoneVerifiedAt = adminPhoneVerifiedAt;
    copy.emailAllowlist.addAll(emailAllowlist);
    copy.dailyReminderEnabled = dailyReminderEnabled;
    copy.dailyReminderTimezone = dailyReminderTimezone;
    copy.dailyReminderInstruction = dailyReminderInstruction;
    copy.dailyReminderTemplateName = dailyReminderTemplateName;
    copy.dailyReminderTemplateLanguage = dailyReminderTemplateLanguage;
    copy.dailyReminderTemplateParams.addAll(dailyReminderTemplateParams);
    copy.dailyReminderFeedUrl = dailyReminderFeedUrl;
    copy.dailyReminderWeeklyValues.putAll(dailyReminderWeeklyValues);
    copy.dailyReminderDateOverrides.putAll(dailyReminderDateOverrides);
    copy.dailyReminderWeeklyPriceMinor.putAll(dailyReminderWeeklyPriceMinor);
    copy.dailyReminderDatePriceOverrides.putAll(dailyReminderDatePriceOverrides);
    copy.orderCutoffEnabled = orderCutoffEnabled;
    copy.orderCutoffHour = orderCutoffHour;
    copy.orderCutoffMinute = orderCutoffMinute;
    copy.orderCutoffTimezone = orderCutoffTimezone;
    copy.batchPreorderEnabled = batchPreorderEnabled;
    copy.batchMinRations = batchMinRations;
    copy.batchPrepayEnabled = batchPrepayEnabled;
    copy.batchPrepayPriceMinor = batchPrepayPriceMinor;
    copy.batchPrepayDeliveryFeeMinor = batchPrepayDeliveryFeeMinor;
    copy.batchPickupAddress = batchPickupAddress;
    copy.checkoutPaymentMethods.addAll(checkoutPaymentMethods);
    copy.operatingHoursEnabled = operatingHoursEnabled;
    copy.operatingHoursTimezone = operatingHoursTimezone;
    copy.operatingHours.putAll(operatingHours);
    copy.vacationEnabled = vacationEnabled;
    copy.vacation = vacation;
    copy.ownerAlertsEnabled = ownerAlertsEnabled;
    copy.ownerAlertsScope = ownerAlertsScope;
    copy.referralCampaign = referralCampaign;
    copy.surveys.addAll(surveys);
    copy.voiceCalls = voiceCalls;
    copy.voicemail = voicemail;
    copy.appointmentRemindersEnabled = appointmentRemindersEnabled;
    copy.appointmentReminderLeadHours = appointmentReminderLeadHours;
    copy.appointmentTemplateName = appointmentTemplateName;
    copy.appointmentTemplateLanguage = appointmentTemplateLanguage;
    copy.appointmentTemplateParams.addAll(appointmentTemplateParams);
    copy.instagramUserId = instagramUserId;
    copy.instagramUsername = instagramUsername;
    copy.instagramAccessToken = instagramAccessToken;
    copy.instagramTokenExpiresAt = instagramTokenExpiresAt;
    copy.instagramConnectedAt = instagramConnectedAt;
    copy.category = category;
    copy.capabilities.addAll(capabilities);
    copy.updatedAt = updatedAt;
    return copy;
  }

  public boolean isPreview() { return preview; }

  private Bot(BotId id, UserId ownerId, String name, String personality, Instant createdAt) {
    this.id = Objects.requireNonNull(id, "id");
    this.ownerId = Objects.requireNonNull(ownerId, "ownerId");
    this.name = requireNonBlank(name, "name");
    this.personality = requireNonBlank(personality, "personality");
    this.status = BotStatus.CREATED;
    // New bots start in WHITELIST (reply to owner + explicitly listed numbers only) so a
    // freshly created bot never auto-replies to every customer before the owner opts in.
    this.replyMode = ReplyMode.WHITELIST;
    this.language = "es";
    this.timezone = DEFAULT_TIMEZONE;
    this.createdAt = Objects.requireNonNull(createdAt, "createdAt");
    this.updatedAt = createdAt;
  }

  public static Bot create(BotId id, UserId ownerId, String name, String personality, Instant now) {
    Bot bot = new Bot(id, ownerId, name, personality, now);
    // Instagram is a base channel like WhatsApp: every bot is born able to connect an IG
    // account, independently of whether a WhatsApp number ever gets attached. Product
    // flavors that set their own capability list (see ProductFlavorPolicy) replace this.
    bot.capabilities.add(CAPABILITY_INSTAGRAM);
    // Voice calls are self-serve (2026-10-15): the capability only shows the panel; nothing
    // answers a call until the owner turns the switch on, and the monthly spend cap still applies.
    bot.capabilities.add(CAPABILITY_VOICE_CALLS);
    // Webhooks and API keys are owner-managed (V125): V73 granted them to every bot that
    // existed then, but bots created afterwards never got the panel.
    bot.capabilities.add(CAPABILITY_INTEGRATIONS);
    return bot;
  }

  /** Factory used by repositories to rebuild a persisted bot. Bypasses the lifecycle
   *  invariants that {@link #attachWhatsappPhoneNumber} enforces — callers are trusted to
   *  supply state that came from a previous save of this bot. */
  public static Bot rehydrate(
      BotId id,
      UserId ownerId,
      String name,
      String personality,
      String avatarUrl,
      String whatsappPhoneNumberId,
      String whatsappNumber,
      String whatsappRegisterPin,
      String whatsappBusinessAccountId,
      BotStatus status,
      ReplyMode replyMode,
      List<E164Phone> whitelist,
      Integer dailyMessageLimit,
      String language,
      Email notificationEmail,
      List<Email> emailAllowlist,
      boolean dailyReminderEnabled,
      String dailyReminderTimezone,
      String dailyReminderInstruction,
      String dailyReminderTemplateName,
      String dailyReminderTemplateLanguage,
      List<String> dailyReminderTemplateParams,
      String dailyReminderFeedUrl,
      boolean orderCutoffEnabled,
      Integer orderCutoffHour,
      Integer orderCutoffMinute,
      String orderCutoffTimezone,
      boolean batchPreorderEnabled,
      int batchMinRations,
      boolean operatingHoursEnabled,
      String operatingHoursTimezone,
      Map<DayOfWeek, DayHours> operatingHours,
      ReferralCampaignSettings referralCampaign,
      VoiceCallSettings voiceCalls,
      List<String> capabilities,
      Instant createdAt,
      Instant updatedAt) {
    Bot bot = new Bot(id, ownerId, name, personality, createdAt);
    bot.avatarUrl = (avatarUrl == null || avatarUrl.isBlank()) ? null : avatarUrl;
    bot.whatsappPhoneNumberId =
        (whatsappPhoneNumberId == null || whatsappPhoneNumberId.isBlank()) ? null : whatsappPhoneNumberId;
    bot.whatsappNumber = (whatsappNumber == null || whatsappNumber.isBlank()) ? null : whatsappNumber;
    bot.whatsappRegisterPin =
        (whatsappRegisterPin == null || whatsappRegisterPin.isBlank()) ? null : whatsappRegisterPin;
    bot.whatsappBusinessAccountId =
        (whatsappBusinessAccountId == null || whatsappBusinessAccountId.isBlank())
            ? null : whatsappBusinessAccountId;
    bot.status = Objects.requireNonNull(status, "status");
    bot.replyMode = Objects.requireNonNull(replyMode, "replyMode");
    bot.whitelist.addAll(Objects.requireNonNull(whitelist, "whitelist"));
    bot.dailyMessageLimit = dailyMessageLimit;
    bot.language = Objects.requireNonNull(language, "language");
    bot.notificationEmail = notificationEmail;
    bot.emailAllowlist.addAll(Objects.requireNonNull(emailAllowlist, "emailAllowlist"));
    bot.dailyReminderEnabled = dailyReminderEnabled;
    bot.dailyReminderTimezone =
        (dailyReminderTimezone == null || dailyReminderTimezone.isBlank()) ? null : dailyReminderTimezone;
    bot.dailyReminderInstruction =
        (dailyReminderInstruction == null || dailyReminderInstruction.isBlank())
            ? null : dailyReminderInstruction;
    bot.dailyReminderTemplateName =
        (dailyReminderTemplateName == null || dailyReminderTemplateName.isBlank())
            ? null : dailyReminderTemplateName;
    bot.dailyReminderTemplateLanguage =
        (dailyReminderTemplateLanguage == null || dailyReminderTemplateLanguage.isBlank())
            ? null : dailyReminderTemplateLanguage;
    if (dailyReminderTemplateParams != null) {
      bot.dailyReminderTemplateParams.addAll(dailyReminderTemplateParams);
    }
    bot.dailyReminderFeedUrl =
        (dailyReminderFeedUrl == null || dailyReminderFeedUrl.isBlank())
            ? null : dailyReminderFeedUrl;
    bot.orderCutoffEnabled = orderCutoffEnabled;
    bot.orderCutoffHour = orderCutoffHour;
    bot.orderCutoffMinute = orderCutoffMinute;
    bot.orderCutoffTimezone =
        (orderCutoffTimezone == null || orderCutoffTimezone.isBlank()) ? null : orderCutoffTimezone;
    bot.batchPreorderEnabled = batchPreorderEnabled;
    bot.batchMinRations = batchMinRations < 1 ? DEFAULT_BATCH_MIN_RATIONS : batchMinRations;
    bot.operatingHoursEnabled = operatingHoursEnabled;
    bot.operatingHoursTimezone =
        (operatingHoursTimezone == null || operatingHoursTimezone.isBlank())
            ? null : operatingHoursTimezone;
    if (referralCampaign != null) {
      bot.referralCampaign = referralCampaign;
    }
    // Bypasses the capability check the same way referralCampaign does above: a bot whose
    // VOICE_CALLS capability was later revoked must still load with its settings intact (the
    // trigger and the panel re-check the capability at use time), or loading would silently drop
    // configuration that a re-grant should restore as-is.
    bot.voiceCalls = voiceCalls;
    if (operatingHours != null) {
      bot.operatingHours.putAll(operatingHours);
    }
    if (capabilities != null) {
      bot.capabilities.addAll(capabilities);
    }
    bot.updatedAt = Objects.requireNonNull(updatedAt, "updatedAt");
    return bot;
  }

  // ── Authorization ──────────────────────────────────────────────────────────

  public void assertOwnedBy(UserId userId) {
    if (!ownerId.equals(userId)) {
      throw new BotOwnershipException(id, ownerId, userId);
    }
  }

  // ── WhatsApp Business API binding ──────────────────────────────────────────

  /** Binds this bot to a WABA phone number. Numbers are pre-provisioned in Meta's Business
   *  Manager — there is no pairing handshake — so the bot is considered CONNECTED as soon
   *  as the {@code phone_number_id} is attached. */
  public void attachWhatsappPhoneNumber(
      String phoneNumberId, String displayPhoneNumber, Instant now) {
    this.whatsappPhoneNumberId = requireNonBlank(phoneNumberId, "phoneNumberId");
    if (displayPhoneNumber != null && !displayPhoneNumber.isBlank()) {
      this.whatsappNumber = displayPhoneNumber;
    }
    this.status = BotStatus.CONNECTED;
    // The number is half of what identifies a voicemail request: a bot whose voice calls were
    // enabled before it had one gets its request here, and a changed number gets a new one.
    syncVoicemailRequest(now);
    this.updatedAt = now;
  }

  /** Learns the bot's own display phone number (e.g. from the {@code display_phone_number} that
   *  rides in every inbound webhook's metadata) when it isn't known yet. No-op if already set or
   *  if the supplied value is blank — so traffic never overwrites a known number. Returns true when
   *  it actually recorded a new number. */
  public boolean ensureWhatsappNumber(String displayPhoneNumber, Instant now) {
    if (displayPhoneNumber == null || displayPhoneNumber.isBlank()) {
      return false;
    }
    if (whatsappNumber != null && !whatsappNumber.isBlank()) {
      return false;
    }
    this.whatsappNumber = displayPhoneNumber;
    this.updatedAt = now;
    return true;
  }

  /** Sets (or clears, when blank/null) the WhatsApp Business Account ID this bot's number belongs
   *  to. Distinct from the {@code phone_number_id}: template management
   *  ({@code POST /<waba-id>/message_templates}) is keyed on the WABA, not the number. Populated
   *  by Embedded Signup onboarding once available, or set manually until then. */
  public void setWhatsappBusinessAccountId(String wabaId, Instant now) {
    this.whatsappBusinessAccountId = (wabaId == null || wabaId.isBlank()) ? null : wabaId.trim();
    this.updatedAt = now;
  }

  /** Marks (or clears) whether this bot's number runs in Meta Coexistence mode. Set true by the
   *  Embedded Signup / Coexistence onboarding once the number is attached; kept out of
   *  {@link #rehydrate}'s signature like the other later-added fields — repositories call this
   *  post-rehydrate. */
  public void setCoexistence(boolean coexistence, Instant now) {
    this.coexistence = coexistence;
    this.updatedAt = now;
  }

  public void setPhoneContactsSync(boolean enabled, Instant now) {
    this.phoneContactsSync = enabled;
    this.updatedAt = Objects.requireNonNull(now, "now");
  }

  public void markPhoneContactsSynced(Instant at) {
    this.phoneContactsSyncedAt = Objects.requireNonNull(at, "at");
    this.updatedAt = at;
  }

  public void setInboundRelayOnly(boolean relayOnly, Instant now) {
    this.inboundRelayOnly = relayOnly;
    this.updatedAt = Objects.requireNonNull(now, "now");
  }

  /** Rehydration-only: restores the relay flag without bumping {@code updatedAt}. */
  public void restoreInboundRelayOnly(boolean relayOnly) {
    this.inboundRelayOnly = relayOnly;
  }

  /** Rehydration-only: restores both sync fields without bumping {@code updatedAt}. */
  public void setPhoneContactsSyncState(boolean enabled, Instant syncedAt) {
    this.phoneContactsSync = enabled;
    this.phoneContactsSyncedAt = syncedAt;
  }

  /** Reverses a WhatsApp binding: clears the {@code phone_number_id} (so inbound webhooks for that
   *  number stop resolving to this bot), the WABA id, the coexistence flag and any register PIN,
   *  and moves the bot to {@link BotStatus#DISCONNECTED}. Config, personality and conversation
   *  history are kept — the owner can reconnect the same or a different number later. Idempotent:
   *  calling it on a bot that is already not CONNECTED is a no-op. Returns true when it actually
   *  changed state, so callers can skip the Meta unsubscribe on a redundant call. */
  public boolean disconnectWhatsapp(Instant now) {
    if (status != BotStatus.CONNECTED && whatsappPhoneNumberId == null) {
      return false;
    }
    this.whatsappPhoneNumberId = null;
    this.whatsappNumber = null;
    this.whatsappRegisterPin = null;
    this.whatsappBusinessAccountId = null;
    this.coexistence = false;
    this.phoneContactsSync = false;
    this.status = BotStatus.DISCONNECTED;
    this.updatedAt = now;
    return true;
  }

  // ── Instagram channel binding ──────────────────────────────────────────────

  /** Binds this bot to an Instagram professional account after a successful Business Login.
   *  Requires {@link #CAPABILITY_INSTAGRAM}. Deliberately does not touch {@link #status} — that
   *  field tracks the WhatsApp binding; each channel's connection state is independent. */
  public void connectInstagram(
      String instagramUserId, String username, String accessToken, Instant expiresAt, Instant now) {
    requireCapability(CAPABILITY_INSTAGRAM);
    this.instagramUserId = requireNonBlank(instagramUserId, "instagramUserId");
    this.instagramUsername = (username == null || username.isBlank()) ? null : username.trim();
    this.instagramAccessToken = requireNonBlank(accessToken, "accessToken");
    this.instagramTokenExpiresAt = Objects.requireNonNull(expiresAt, "expiresAt");
    this.instagramConnectedAt = now;
    this.updatedAt = now;
  }

  /** Records a refreshed long-lived token. Rejected while no account is connected. */
  public void refreshInstagramToken(String accessToken, Instant expiresAt, Instant now) {
    if (instagramUserId == null) {
      throw new IllegalStateException("no instagram account connected");
    }
    this.instagramAccessToken = requireNonBlank(accessToken, "accessToken");
    this.instagramTokenExpiresAt = Objects.requireNonNull(expiresAt, "expiresAt");
    this.updatedAt = now;
  }

  /** Reverses the Instagram binding: clears the account id, handle and token so inbound webhooks
   *  for that account stop resolving to this bot. {@link #status} is untouched — WhatsApp keeps
   *  working. Idempotent; returns true when it actually changed state. */
  public boolean disconnectInstagram(Instant now) {
    if (instagramUserId == null) {
      return false;
    }
    this.instagramUserId = null;
    this.instagramUsername = null;
    this.instagramAccessToken = null;
    this.instagramTokenExpiresAt = null;
    this.instagramConnectedAt = null;
    this.updatedAt = now;
    return true;
  }

  /** Rehydration-only setter: restores the persisted Instagram binding without the capability
   *  check, so a bot whose capability was later revoked still loads (webhook routing and the
   *  connect flow re-check the capability at use time). Preserves {@code updatedAt}. */
  public void setInstagramConnection(
      String instagramUserId,
      String username,
      String accessToken,
      Instant expiresAt,
      Instant connectedAt) {
    this.instagramUserId =
        (instagramUserId == null || instagramUserId.isBlank()) ? null : instagramUserId;
    this.instagramUsername = (username == null || username.isBlank()) ? null : username;
    this.instagramAccessToken = (accessToken == null || accessToken.isBlank()) ? null : accessToken;
    this.instagramTokenExpiresAt = expiresAt;
    this.instagramConnectedAt = connectedAt;
  }

  public boolean isInstagramConnected() {
    return instagramUserId != null && instagramAccessToken != null;
  }

  /** A WhatsApp number is attached (the same test that decides whether a send can leave). */
  public boolean isWhatsappConnected() {
    return whatsappPhoneNumberId != null;
  }

  /** WhatsApp or Instagram: the two channels an assistant can be put on through its owner
   *  thread. Website chat and voice calls have their own settings and do not count here. */
  public boolean hasConnectedChannel() {
    return isWhatsappConnected() || isInstagramConnected();
  }

  // ── Settings ───────────────────────────────────────────────────────────────

  public void rename(String name, Instant now) {
    this.name = requireNonBlank(name, "name");
    edited.add(Editable.NAME);
    syncVoicemailRequest(now); // the announcement names the business
    this.updatedAt = now;
  }

  public void changePersonality(String personality, Instant now) {
    this.personality = requireNonBlank(personality, "personality");
    edited.add(Editable.PERSONALITY);
    this.updatedAt = now;
  }

  /** Sets (or with blank removes) a photo/URL avatar. Every non-pet avatar write goes through
   *  here — uploads, URLs, removal and the WhatsApp import — so it is the one place that drops a
   *  previous pet look (colour, hair, hair colour and glasses). */
  public void changeAvatar(String avatarUrl, Instant now) {
    this.avatarUrl = (avatarUrl == null || avatarUrl.isBlank()) ? null : avatarUrl;
    this.avatarLook = null;
    this.updatedAt = now;
  }

  /** Makes the ExpressAi pet wearing {@code look} the avatar, replacing any earlier look as a
   *  whole. {@code renderedJpegDataUrl} is the dashboard's 512px render of that pet, stored as the
   *  image avatar so WhatsApp and every other image reader need no pet awareness. */
  public void choosePet(PetLook look, String renderedJpegDataUrl, Instant now) {
    Objects.requireNonNull(look, "look");
    if (renderedJpegDataUrl == null || !renderedJpegDataUrl.startsWith("data:image/jpeg")) {
      throw new IllegalArgumentException("a pet avatar needs its JPEG render (data:image/jpeg)");
    }
    this.avatarLook = look;
    this.avatarUrl = renderedJpegDataUrl;
    this.updatedAt = now;
  }

  /** The owner's switches for the supervisor's two emails. */
  public void chooseSupervisorEmails(boolean brief, boolean urgent, Instant now) {
    this.supervisorBriefEmail = brief;
    this.supervisorUrgentEmail = urgent;
    this.updatedAt = Objects.requireNonNull(now, "now");
  }

  /** Rehydration-only. */
  public void restoreSupervisorEmails(boolean brief, boolean urgent) {
    this.supervisorBriefEmail = brief;
    this.supervisorUrgentEmail = urgent;
  }

  public boolean supervisorBriefEmail() { return supervisorBriefEmail; }

  public boolean supervisorUrgentEmail() { return supervisorUrgentEmail; }

  /** Rehydration-only: restores the pet look without bumping {@code updatedAt}. */
  public void restoreAvatarPet(PetLook look) {
    this.avatarLook = look;
  }

  /** Sets (or with null clears) the brand palette used by generated creatives. Validation of
   *  the hex shape lives in {@link BrandColors} itself, so a bad value can never be stored. */
  public void setBrandColors(BrandColors colors, Instant now) {
    this.brandColors = colors;
    this.updatedAt = now;
  }

  public void changeReplyMode(ReplyMode mode, Instant now) {
    this.replyMode = Objects.requireNonNull(mode, "mode");
    this.updatedAt = now;
  }

  public void replaceWhitelist(List<E164Phone> numbers, Instant now) {
    Objects.requireNonNull(numbers, "numbers");
    this.whitelist.clear();
    this.whitelist.addAll(numbers);
    this.updatedAt = now;
  }

  /** Records the 2FA PIN this app used to register the bot's WABA phone number with the Cloud
   *  API. Set once after a successful {@code POST /<pnid>/register}; future restarts re-register
   *  with the same PIN so 2FA stays unbroken. */
  public void assignWhatsappRegisterPin(String pin, Instant now) {
    if (pin == null || pin.isBlank()) {
      throw new IllegalArgumentException("pin must not be blank");
    }
    if (!pin.matches("\\d{6}")) {
      throw new IllegalArgumentException("pin must be 6 digits");
    }
    this.whatsappRegisterPin = pin;
    this.updatedAt = now;
  }

  public void replaceEmailAllowlist(List<Email> emails, Instant now) {
    Objects.requireNonNull(emails, "emails");
    LinkedHashMap<String, Email> deduped = new LinkedHashMap<>();
    for (Email email : emails) {
      deduped.putIfAbsent(email.value(), email);
    }
    this.emailAllowlist.clear();
    this.emailAllowlist.addAll(deduped.values());
    this.updatedAt = now;
  }

  public void setNotificationEmail(Email email, Instant now) {
    this.notificationEmail = email;
    this.updatedAt = now;
  }

  /** Binds this bot's admin WhatsApp number after a completed handshake (code texted to THIS
   *  bot + email confirmation). Per-bot on purpose: linking here grants admin on this bot only.
   *  {@code digitsOnlyPhone} is the verified sender's digits, never user-typed input. */
  public void linkAdminPhone(String digitsOnlyPhone, Instant now) {
    if (digitsOnlyPhone == null || digitsOnlyPhone.isBlank()
        || !digitsOnlyPhone.chars().allMatch(Character::isDigit)) {
      throw new IllegalArgumentException("admin phone must be digits-only: " + digitsOnlyPhone);
    }
    edited.add(Editable.ADMIN_PHONE);
    this.adminPhone = digitsOnlyPhone;
    this.adminPhoneVerifiedAt = Objects.requireNonNull(now, "now");
    this.updatedAt = now;
  }

  public void unlinkAdminPhone(Instant now) {
    edited.add(Editable.ADMIN_PHONE);
    this.adminPhone = null;
    this.adminPhoneVerifiedAt = null;
    this.updatedAt = Objects.requireNonNull(now, "now");
  }

  public boolean hasVerifiedAdminPhone() {
    return adminPhone != null && adminPhoneVerifiedAt != null;
  }

  public java.util.Optional<String> adminPhone() {
    return java.util.Optional.ofNullable(adminPhone);
  }

  public java.util.Optional<Instant> adminPhoneVerifiedAt() {
    return java.util.Optional.ofNullable(adminPhoneVerifiedAt);
  }

  /** Repository-only setter, kept out of {@link #rehydrate}'s signature like the other
   *  later-added fields — repositories call this post-rehydrate. */
  public void setAdminPhoneLink(String phone, Instant verifiedAt) {
    edited.add(Editable.ADMIN_PHONE);
    this.adminPhone = phone;
    this.adminPhoneVerifiedAt = verifiedAt;
  }

  public void setDailyMessageLimit(int limit, Instant now) {
    if (limit <= 0) {
      throw new IllegalArgumentException("dailyMessageLimit must be positive");
    }
    this.dailyMessageLimit = limit;
    this.updatedAt = now;
  }

  public void clearDailyMessageLimit(Instant now) {
    this.dailyMessageLimit = null;
    this.updatedAt = now;
  }

  public void setLanguage(String language, Instant now) {
    if (!SUPPORTED_LANGUAGES.contains(language)) {
      throw new IllegalArgumentException("unsupported language: " + language);
    }
    edited.add(Editable.LANGUAGE);
    this.language = language;
    syncVoicemailRequest(now); // the announcement is spoken in the bot's language
    this.updatedAt = now;
  }

  /** Sets the business timezone. IANA id; blank is refused rather than silently kept, so a
   *  form that posts "" surfaces as a 400 instead of a bot quietly staying on the old zone. */
  public void setTimezone(String timezone, Instant now) {
    requireNonBlank(timezone, "timezone");
    try {
      ZoneId.of(timezone);
    } catch (DateTimeException ex) {
      throw new IllegalArgumentException("unknown timezone: " + timezone);
    }
    edited.add(Editable.TIMEZONE);
    this.timezone = timezone;
    this.updatedAt = now;
  }

  /** Replaces the business profile. A changed website invalidates the brief: a new site goes
   *  PENDING (the settings service submits the fetch), a cleared site drops the knowledge. The
   *  same site keeps whatever brief it has — an owner editing the description must not trigger a
   *  refetch. */
  public void setBusinessProfile(BusinessProfile profile, Instant now) {
    Objects.requireNonNull(profile, "profile");
    String before = this.businessProfile.website();
    String after = profile.website();
    edited.add(Editable.BUSINESS_PROFILE);
    this.businessProfile = profile;
    if (!Objects.equals(before, after)) {
      edited.add(Editable.WEBSITE_KNOWLEDGE);
      this.websiteKnowledge = after == null ? WebsiteKnowledge.NONE : WebsiteKnowledge.pending(now);
    }
    this.updatedAt = now;
  }

  /** Owner-requested re-read of the website. Refused without a website — nothing to fetch. */
  public void requestWebsiteRefresh(Instant now) {
    if (businessProfile.website() == null) {
      throw new IllegalStateException("bot has no website to refresh");
    }
    edited.add(Editable.WEBSITE_KNOWLEDGE);
    this.websiteKnowledge = WebsiteKnowledge.pending(now);
    this.updatedAt = now;
  }

  public void completeWebsiteFetch(String brief, Instant now) {
    edited.add(Editable.WEBSITE_KNOWLEDGE);
    this.websiteKnowledge = this.websiteKnowledge.ready(brief, now);
    this.updatedAt = now;
  }

  public void failWebsiteFetch(String error, Instant now) {
    edited.add(Editable.WEBSITE_KNOWLEDGE);
    this.websiteKnowledge = this.websiteKnowledge.failed(error, now);
    this.updatedAt = now;
  }

  /** Persistence-only: sets both values verbatim after {@code rehydrate}, touching neither the
   *  fetch queue nor {@code updatedAt}. Never call from application code. */
  public void restoreBusinessProfile(BusinessProfile profile, WebsiteKnowledge knowledge) {
    this.businessProfile = Objects.requireNonNull(profile, "profile");
    this.websiteKnowledge = Objects.requireNonNull(knowledge, "knowledge");
  }

  /** Assigns the bot's vertical / use-case category (platform/admin action). */
  public void setCategory(BotCategory category, Instant now) {
    this.category = Objects.requireNonNull(category, "category");
    this.updatedAt = now;
  }

  /** Configures the proactive reminder feature at the bot level. Owner picks a TIMEZONE
   *  (clock interpretation for customer-supplied times) and optionally an INSTRUCTION (text
   *  for the recurring daily reminder). Instruction is optional — a bot that only handles
   *  one-shot reminders (e.g. appointment confirmations) doesn't need it; the daily-reminder
   *  scheduler simply skips bots whose instruction is blank. The reminder TIME is not
   *  owner-configurable — each customer picks their own via natural-language conversation
   *  with the LLM, which calls {@code set_reminder_preferences} / {@code set_oneshot_reminder}. */
  public void configureDailyReminder(
      boolean enabled,
      String timezone,
      String instruction,
      Instant now) {
    if (enabled) {
      requireNonBlank(timezone, "timezone");
    }
    if (timezone != null && !timezone.isBlank()) {
      try {
        ZoneId.of(timezone);
      } catch (ZoneRulesException ex) {
        throw new IllegalArgumentException("unknown timezone: " + timezone);
      }
    }
    this.dailyReminderEnabled = enabled;
    this.dailyReminderTimezone = (timezone == null || timezone.isBlank()) ? null : timezone;
    this.dailyReminderInstruction =
        (instruction == null || instruction.isBlank()) ? null : instruction.trim();
    this.updatedAt = now;
  }

  /** Sentinel parameter value substituted, per recipient, with the customer's name/label at send
   *  time. Any other parameter value is sent verbatim. */
  public static final String TEMPLATE_PARAM_CUSTOMER_NAME = "{{name}}";

  /** Sentinel parameter value replaced, at send time, with today's value fetched from
   *  {@link #dailyReminderFeedUrl}. Lets a variable change arbitrarily per day from an
   *  owner-controlled source, without daily manual edits. */
  public static final String TEMPLATE_PARAM_FEED = "{{feed}}";

  /** Sentinel parameter value replaced, at send time, with the bot's next available
   *  delivery/service day (today if open and before the cutoff, else the next open day). Lets a
   *  reminder template state when an order placed now will actually be fulfilled — e.g. an order
   *  on a closed Saturday is for the next open Monday. Requires {@link #operatingHoursEnabled}. */
  public static final String TEMPLATE_PARAM_NEXT_DAY = "{{next_day}}";

  /** Sentinel parameter value replaced, at send time, with a sentence-ready phrase for the bot's
   *  service day: "Hoy"/"Today" when an order placed now is for today (open day, before the cutoff),
   *  else the article-prefixed day name ("El lunes"/"Monday"). Unlike {@link #TEMPLATE_PARAM_NEXT_DAY}
   *  (which always writes the weekday + date), this reads naturally at the start of a reminder —
   *  e.g. "{{service_day}} en Cocina Ejemplo preparamos {{feed}}". Requires
   *  {@link #operatingHoursEnabled}. */
  public static final String TEMPLATE_PARAM_SERVICE_DAY = "{{service_day}}";

  /** Appointment-template slot: the booked event's summary ("entrega de marmitas", "cita con el
   *  Dr. García"). Resolved per appointment by the reminder scheduler. */
  public static final String TEMPLATE_PARAM_APPOINTMENT_SUMMARY = "{{summary}}";

  /** Appointment-template slot: when the event is, phrased in the bot's language against the
   *  bot clock ("mañana a las 10:00" / "el lunes 2026-07-20 a las 10:00"). */
  public static final String TEMPLATE_PARAM_APPOINTMENT_WHEN = "{{when}}";

  /** Sets (or clears, when blank/null) the URL fetched at send time to resolve the
   *  {@link #TEMPLATE_PARAM_FEED} slot. Owner-controlled endpoint returning today's value. */
  public void setDailyReminderFeedUrl(String url, Instant now) {
    this.dailyReminderFeedUrl = (url == null || url.isBlank()) ? null : url.trim();
    this.updatedAt = now;
  }

  /** Replaces the weekly values and per-date overrides used to resolve the {@link #TEMPLATE_PARAM_FEED}
   *  slot. {@code weekly} maps weekdays to that day's value (blank/null values are dropped, so a day
   *  can be left without a value); {@code overrides} maps specific dates to a value that wins
   *  over the weekly rotation for that date. Both are optional — pass empty maps to clear. Lets the
   *  owner set the rotation once (and add specials per date) instead of editing a daily feed. */
  public void setDailyReminderValues(
      Map<DayOfWeek, String> weekly, Map<LocalDate, String> overrides, Instant now) {
    this.dailyReminderWeeklyValues.clear();
    if (weekly != null) {
      weekly.forEach((day, value) -> {
        if (day != null && value != null && !value.isBlank()) {
          this.dailyReminderWeeklyValues.put(day, value.trim());
        }
      });
    }
    this.dailyReminderDateOverrides.clear();
    if (overrides != null) {
      overrides.forEach((date, value) -> {
        if (date != null && value != null && !value.isBlank()) {
          this.dailyReminderDateOverrides.put(date, value.trim());
        }
      });
    }
    this.updatedAt = now;
  }

  /** Resolves the reminder value for {@code date} (interpreted in the bot's reminder timezone by the
   *  caller): a per-date override wins, else the weekly rotation for that weekday, else empty when no
   *  value is configured for the day (the caller then falls back to {@link #dailyReminderFeedUrl}). */
  public Optional<String> dailyReminderValueFor(LocalDate date) {
    Objects.requireNonNull(date, "date");
    String override = dailyReminderDateOverrides.get(date);
    if (override != null) {
      return Optional.of(override);
    }
    return Optional.ofNullable(dailyReminderWeeklyValues.get(date.getDayOfWeek()));
  }

  /** First date on or after {@code fromInclusive}, scanning up to {@code withinDays} days ahead,
   *  whose configured value (a per-date override, else the weekly rotation) equals {@code dish}
   *  (case-insensitive, trimmed). Lets the system resolve "the day you serve feijoada" from the
   *  weekly values deterministically, instead of relying on the model to do weekday→date arithmetic
   *  (which it got wrong, scheduling a reminder one day off). Empty when the dish is not among the configured values
   *  anywhere in the window. */
  public Optional<LocalDate> nextValueDateFor(String dish, LocalDate fromInclusive, int withinDays) {
    if (dish == null || dish.isBlank()) {
      return Optional.empty();
    }
    Objects.requireNonNull(fromInclusive, "fromInclusive");
    String target = dish.trim();
    for (int i = 0; i <= withinDays; i++) {
      LocalDate date = fromInclusive.plusDays(i);
      if (dailyReminderValueFor(date).filter(v -> v.equalsIgnoreCase(target)).isPresent()) {
        return Optional.of(date);
      }
    }
    return Optional.empty();
  }

  /** Price charged per ración on {@code date}: a per-date price override wins, else the weekday's
   *  price, else the flat {@link #batchPrepayPriceMinor}. So a bot with per-dish prices charges
   *  the day's dish price, while a bot with none keeps the single flat price (backward compatible).
   *  Empty only when prepay has no flat price configured at all. */
  public Optional<Long> rationPriceFor(LocalDate date) {
    Objects.requireNonNull(date, "date");
    Long override = dailyReminderDatePriceOverrides.get(date);
    if (override != null) {
      return Optional.of(override);
    }
    Long weekly = dailyReminderWeeklyPriceMinor.get(date.getDayOfWeek());
    if (weekly != null) {
      return Optional.of(weekly);
    }
    return batchPrepayPriceMinor();
  }

  /** Sets the optional per-dish prices (EUR cents) that {@link #rationPriceFor} resolves. Kept
   *  separate from {@link #setDailyReminderValues} so saving values never wipes prices (and vice
   *  versa). Null/blank-free maps replace the current ones; pass empty maps to clear. Values below
   *  {@link #MIN_PREPAY_PRICE_MINOR} are rejected. */
  public void setDailyReminderPrices(
      Map<DayOfWeek, Long> weekly, Map<LocalDate, Long> overrides, Instant now) {
    this.dailyReminderWeeklyPriceMinor.clear();
    if (weekly != null) {
      weekly.forEach((day, price) -> {
        if (day != null && price != null) {
          requireValidPrepayPrice(price);
          this.dailyReminderWeeklyPriceMinor.put(day, price);
        }
      });
    }
    this.dailyReminderDatePriceOverrides.clear();
    if (overrides != null) {
      overrides.forEach((date, price) -> {
        if (date != null && price != null) {
          requireValidPrepayPrice(price);
          this.dailyReminderDatePriceOverrides.put(date, price);
        }
      });
    }
    this.updatedAt = now;
  }

  private static void requireValidPrepayPrice(long price) {
    if (price < MIN_PREPAY_PRICE_MINOR) {
      throw new IllegalArgumentException(
          "ración price must be at least " + MIN_PREPAY_PRICE_MINOR + " minor units");
    }
  }

  /** Binds an approved WhatsApp template to the daily reminder, so it can be sent to customers
   *  even outside the 24-hour service window (free-form text is rejected there). Blank name or
   *  language clears the binding (the reminder falls back to in-window free-form text). The
   *  {@code params} fill the template's {@code {{1}}, {{2}}, …} in order; use
   *  {@link #TEMPLATE_PARAM_CUSTOMER_NAME} for the per-customer name slot. Domain-neutral — what
   *  the template says is entirely the owner's choice. */
  public void setDailyReminderTemplate(
      String templateName, String language, List<String> params, Instant now) {
    boolean clearing = templateName == null || templateName.isBlank()
        || language == null || language.isBlank();
    this.dailyReminderTemplateName = clearing ? null : templateName.trim();
    this.dailyReminderTemplateLanguage = clearing ? null : language.trim();
    this.dailyReminderTemplateParams.clear();
    if (!clearing && params != null) {
      this.dailyReminderTemplateParams.addAll(params);
    }
    this.updatedAt = now;
  }

  /** Owner-facing configuration of the appointment-reminders automation. Requires
   *  {@link #CAPABILITY_APPOINTMENTS} — booking is platform-provisioned per bot, like surveys.
   *  {@code leadHours} null falls back to {@link #DEFAULT_APPOINTMENT_LEAD_HOURS}. Template
   *  binding follows {@link #setDailyReminderTemplate} semantics: blank name or language clears
   *  it (reminders then only reach customers inside the 24h window), {@code params} fill the
   *  template slots in order — use {@link #TEMPLATE_PARAM_CUSTOMER_NAME},
   *  {@link #TEMPLATE_PARAM_APPOINTMENT_SUMMARY} and {@link #TEMPLATE_PARAM_APPOINTMENT_WHEN}
   *  for the per-appointment slots. */
  public void configureAppointmentReminders(
      boolean enabled,
      Integer leadHours,
      String templateName,
      String templateLanguage,
      List<String> templateParams,
      Instant now) {
    requireCapability(CAPABILITY_APPOINTMENTS);
    if (leadHours != null && (leadHours < 1 || leadHours > 168)) {
      throw new IllegalArgumentException("appointmentReminderLeadHours must be in 1..168");
    }
    setAppointmentReminders(enabled, leadHours, templateName, templateLanguage, templateParams, now);
  }

  /** Rehydrate-safe sibling of {@link #configureAppointmentReminders}: applies stored state
   *  without the capability guard (persisted state was valid when written — same pattern as
   *  {@code setSurveys}). */
  public void setAppointmentReminders(
      boolean enabled,
      Integer leadHours,
      String templateName,
      String templateLanguage,
      List<String> templateParams,
      Instant now) {
    boolean clearingTemplate = templateName == null || templateName.isBlank()
        || templateLanguage == null || templateLanguage.isBlank();
    this.appointmentRemindersEnabled = enabled;
    this.appointmentReminderLeadHours = leadHours;
    this.appointmentTemplateName = clearingTemplate ? null : templateName.trim();
    this.appointmentTemplateLanguage = clearingTemplate ? null : templateLanguage.trim();
    this.appointmentTemplateParams.clear();
    if (!clearingTemplate && templateParams != null) {
      this.appointmentTemplateParams.addAll(templateParams);
    }
    this.updatedAt = now;
  }

  /** Configures the same-day order cutoff. After {@code hour:minute} in the bot's {@code timezone},
   *  the bot must never offer or confirm delivery for TODAY — only the next available day onward.
   *  The rule is enforced by injecting a computed, imperative directive into the LLM system prompt
   *  (see IngestService), because a soft rule buried in free-text personality gets drifted past.
   *  Timezone is its own field rather than shared with {@link #configureDailyReminder} so the
   *  cutoff works even when proactive reminders are off. */
  public void configureOrderCutoff(
      boolean enabled,
      Integer hour,
      Integer minute,
      String timezone,
      Instant now) {
    if (enabled) {
      if (hour == null) {
        throw new IllegalArgumentException("orderCutoffHour must not be null when enabled");
      }
      requireNonBlank(timezone, "timezone");
    }
    if (hour != null && (hour < 0 || hour > 23)) {
      throw new IllegalArgumentException("orderCutoffHour must be in 0..23");
    }
    if (minute != null && (minute < 0 || minute > 59)) {
      throw new IllegalArgumentException("orderCutoffMinute must be in 0..59");
    }
    if (timezone != null && !timezone.isBlank()) {
      try {
        ZoneId.of(timezone);
      } catch (ZoneRulesException ex) {
        throw new IllegalArgumentException("unknown timezone: " + timezone);
      }
    }
    this.orderCutoffEnabled = enabled;
    this.orderCutoffHour = hour;
    this.orderCutoffMinute = minute;
    this.orderCutoffTimezone = (timezone == null || timezone.isBlank()) ? null : timezone;
    this.updatedAt = now;
  }

  /** Configures the batch pre-order feature: when enabled, customers pledge rations for the day by
   *  tapping the broadcast's quick-reply buttons, and the kitchen "opens" once the day's pledged
   *  rations reach {@code minRations}. The pledge day boundary reuses the same-day order cutoff
   *  (see {@link #configureOrderCutoff}) so a tap after the cutoff counts toward the next day.
   *
   *  <p>{@code minRations} is only required when enabling; a null value while disabling leaves the
   *  previously configured threshold intact (so re-enabling restores it). */
  /** Replaces the bot's referral marketing campaign configuration. The supplied settings object is
   *  already validated (percentages, counts, milestone size); we just store it. Requires the bot to
   *  be provisioned with {@link #CAPABILITY_REFERRAL} — referrals are a per-vertical feature, so a
   *  bot without the capability (e.g. an HR bot) cannot run a campaign at all. */
  public void configureReferralCampaign(ReferralCampaignSettings settings, Instant now) {
    requireCapability(CAPABILITY_REFERRAL);
    this.referralCampaign = java.util.Objects.requireNonNull(settings, "settings");
    this.updatedAt = now;
  }

  public ReferralCampaignSettings referralCampaign() {
    return referralCampaign;
  }

  /** Adds or replaces (by id) one of the bot's WhatsApp Flow surveys. The settings object is
   *  already validated; here we enforce the cross-survey invariant: trigger commands must be
   *  unique per bot, or inbound routing would be ambiguous. Requires {@link #CAPABILITY_SURVEYS} —
   *  the survey automation is generalist but still platform-provisioned per bot. */
  public void putSurvey(SurveySettings settings, Instant now) {
    requireCapability(CAPABILITY_SURVEYS);
    java.util.Objects.requireNonNull(settings, "settings");
    for (SurveySettings other : surveys) {
      if (!other.id().equals(settings.id())
          && other.triggerCommand().equalsIgnoreCase(settings.triggerCommand())) {
        throw new IllegalArgumentException(
            "another survey already uses the trigger command '" + settings.triggerCommand() + "'");
      }
    }
    surveys.removeIf(s -> s.id().equals(settings.id()));
    surveys.add(settings);
    this.updatedAt = now;
  }

  /** Removes one of the bot's surveys by id, returning it so the caller can retire its published
   *  flow on the WABA. Empty when the id is unknown. */
  public Optional<SurveySettings> removeSurvey(String surveyId, Instant now) {
    requireCapability(CAPABILITY_SURVEYS);
    Optional<SurveySettings> removed =
        surveys.stream().filter(s -> s.id().equals(surveyId)).findFirst();
    if (removed.isPresent()) {
      surveys.removeIf(s -> s.id().equals(surveyId));
      this.updatedAt = now;
    }
    return removed;
  }

  /** One of the bot's surveys by id. */
  public Optional<SurveySettings> surveyById(String surveyId) {
    return surveys.stream().filter(s -> s.id().equals(surveyId)).findFirst();
  }

  /** The sendable survey whose trigger command the customer text matches, if any. */
  public Optional<SurveySettings> surveyMatching(String text) {
    return surveys.stream().filter(s -> s.ready() && s.matches(text)).findFirst();
  }

  /** Rehydration-only setter: restores persisted surveys without the capability check, so a bot
   *  whose capability was later revoked still loads (the trigger and the panel re-check the
   *  capability at use time). */
  public void setSurveys(List<SurveySettings> settings, Instant updatedAt) {
    if (settings != null) {
      this.surveys.clear();
      this.surveys.addAll(settings);
      this.updatedAt = updatedAt;
    }
  }

  /** The bot's surveys, newest last (insertion order). */
  public List<SurveySettings> surveys() {
    return List.copyOf(surveys);
  }

  public Optional<VoiceCallSettings> voiceCalls() {
    return Optional.ofNullable(voiceCalls);
  }

  /** Sets the bot's voice-call configuration. Requires {@link #CAPABILITY_VOICE_CALLS}.
   *  Enabling requests the voice line on the number (see {@link #syncVoicemailRequest}): Meta
   *  voicemail first, then the call button itself — voicemail is the never-silence safety net of
   *  an always-open button, so both are steps of enabling, not separate settings. Disabling
   *  requests the call button OFF (see {@link #requestLineOff}): a button whose AI answering is
   *  off would reach an agent that refuses every call, which is worse than no button at all. */
  public void configureVoiceCalls(VoiceCallSettings settings, Instant now) {
    requireCapability(CAPABILITY_VOICE_CALLS);
    this.voiceCalls = Objects.requireNonNull(settings, "settings");
    if (settings.enabled()) {
      syncVoicemailRequest(now);
    } else {
      requestLineOff(now);
    }
    this.updatedAt = now;
  }

  /** Turns the call button off on the number the platform last provisioned — the row's own
   *  number, not the bot's current one, because that is where the button was turned on. A row
   *  that never left NONE has nothing to turn off, and a DISABLING row keeps its request time.
   *  Every other state (PENDING, READY, FAILED — an enable that half-ran, or a turn-off that
   *  failed and is being retried by this save) becomes DISABLING: Meta's
   *  {@code calling.status DISABLED} is free and idempotent, so asking twice costs nothing. */
  private void requestLineOff(Instant now) {
    if (voicemail.status() == null || voicemail.isDisabling()
        || voicemail.phoneNumberId() == null) {
      return;
    }
    this.voicemail = VoicemailProvisioning.disabling(voicemail.phoneNumberId(), now);
    edited.add(Editable.VOICEMAIL);
  }

  /** The turn-off ran: Meta no longer shows the call button. Back to NONE, so the next enable
   *  opens a fresh request (voicemail and button) rather than trusting an old READY row. */
  public void completeLineOff(Instant now) {
    this.voicemail = VoicemailProvisioning.NONE;
    edited.add(Editable.VOICEMAIL);
    this.updatedAt = now;
  }

  /** The one rule for opening a voicemail request: PENDING iff voice calls are enabled AND a
   *  number exists AND the row is not already for (script, number) in ANY status. READY stays;
   *  PENDING keeps its request time; FAILED for the same pair stays terminal — a settings save
   *  or a same-number re-attach must never re-spend TTS + Meta on a request that already
   *  failed. Only a different script (name, greeting name, language) or a different number opens
   *  a new request; {@link #requestVoicemailReapply} is the sole unconditional path. Called from
   *  every mutation that changes an input: settings, number, name, language. */
  private void syncVoicemailRequest(Instant now) {
    if (voiceCalls == null || !voiceCalls.enabled() || whatsappPhoneNumberId == null) {
      return;
    }
    String script = voicemailScript();
    if (!voicemail.isFor(script, whatsappPhoneNumberId)) {
      this.voicemail = VoicemailProvisioning.pending(script, whatsappPhoneNumberId, now);
      edited.add(Editable.VOICEMAIL);
    }
  }

  /** The announcement the platform provisions for this bot, rendered from the current name,
   *  greeting name and language. Deterministic, so the same inputs always compare equal to
   *  what a stored row carries. */
  public String voicemailScript() {
    String greetingName = voiceCalls == null ? null : voiceCalls.greetingName();
    return VoicemailAnnouncement.render(language, name, greetingName);
  }

  /** Owner-requested re-provisioning (a FAILED row, or a Meta-side reset). Unconditional: the
   *  owner clicked, so the row goes PENDING even when it reads READY or FAILED. Requires the
   *  capability and a number — without a number there is nothing to provision on, and a
   *  PENDING row nobody can run would sit on the panel forever. With voice calls not switched
   *  on (off, or never configured) it retries the turn-off instead, on the row's own number, and
   *  does nothing when there is no row: re-applying must never turn on a call button the owner
   *  has not asked for. */
  public void requestVoicemailReapply(Instant now) {
    requireCapability(CAPABILITY_VOICE_CALLS);
    if (voiceCalls == null || !voiceCalls.enabled()) {
      if (voicemail.status() != null && voicemail.phoneNumberId() != null) {
        this.voicemail = VoicemailProvisioning.disabling(voicemail.phoneNumberId(), now);
        edited.add(Editable.VOICEMAIL);
        this.updatedAt = now;
      }
      return;
    }
    if (whatsappPhoneNumberId == null) {
      throw new IllegalStateException("bot has no WhatsApp number to provision voicemail on");
    }
    this.voicemail = VoicemailProvisioning.pending(voicemailScript(), whatsappPhoneNumberId, now);
    edited.add(Editable.VOICEMAIL);
    this.updatedAt = now;
  }

  public void completeVoicemail(String mediaId, Instant now) {
    this.voicemail = this.voicemail.ready(mediaId, now);
    edited.add(Editable.VOICEMAIL);
    this.updatedAt = now;
  }

  public void failVoicemail(String reason, Instant now) {
    this.voicemail = this.voicemail.failed(reason, now);
    edited.add(Editable.VOICEMAIL);
    this.updatedAt = now;
  }

  /** Persistence-only: sets the value verbatim after {@code rehydrate}, touching neither the
   *  provisioning queue nor {@code updatedAt}. Never call from application code. */
  public void restoreVoicemail(VoicemailProvisioning provisioning) {
    this.voicemail = Objects.requireNonNull(provisioning, "provisioning");
  }

  public VoicemailProvisioning voicemail() { return voicemail; }

  public void configureBatchPreorder(boolean enabled, Integer minRations, Instant now) {
    if (enabled && (minRations == null || minRations < 1)) {
      throw new IllegalArgumentException("batchMinRations must be >= 1 when enabled");
    }
    if (minRations != null && minRations < 1) {
      throw new IllegalArgumentException("batchMinRations must be >= 1");
    }
    this.batchPreorderEnabled = enabled;
    if (minRations != null) {
      this.batchMinRations = minRations;
    }
    this.updatedAt = now;
  }

  /** Minimum Stripe charge for the payment rails we restrict to (Bizum floor is €0.50). */
  public static final long MIN_PREPAY_PRICE_MINOR = 50;

  /** Configures the pay-first model for batch pre-orders: when {@code enabled}, every pledge must
   *  be paid online before it counts toward the day's tally or gets delivered. {@code priceMinor}
   *  is the per-ración price in minor units (EUR cents) — required when enabling, kept when
   *  disabling so re-enabling restores it. {@code deliveryFeeMinor} is the optional per-order
   *  home-delivery surcharge (pickup stays free); zero or null clears it. Kept out of
   *  {@link #rehydrate}'s signature on purpose (same pattern as {@link #setDailyReminderValues});
   *  repositories call this after rehydrating. */
  public void configureBatchPrepay(
      boolean enabled, Long priceMinor, Long deliveryFeeMinor, Instant now) {
    if (enabled && (priceMinor == null || priceMinor < MIN_PREPAY_PRICE_MINOR)) {
      throw new IllegalArgumentException(
          "batchPrepayPriceMinor must be >= " + MIN_PREPAY_PRICE_MINOR + " when enabled");
    }
    if (priceMinor != null && priceMinor < MIN_PREPAY_PRICE_MINOR) {
      throw new IllegalArgumentException(
          "batchPrepayPriceMinor must be >= " + MIN_PREPAY_PRICE_MINOR);
    }
    if (deliveryFeeMinor != null && deliveryFeeMinor < 0) {
      throw new IllegalArgumentException("batchPrepayDeliveryFeeMinor must be >= 0");
    }
    this.batchPrepayEnabled = enabled;
    if (priceMinor != null) {
      this.batchPrepayPriceMinor = priceMinor;
    }
    this.batchPrepayDeliveryFeeMinor =
        (deliveryFeeMinor == null || deliveryFeeMinor == 0) ? null : deliveryFeeMinor;
    this.updatedAt = now;
  }

  /** Sets (or clears, when blank) the pickup address named in pickup payment confirmations.
   *  Kept out of {@link #rehydrate} like the other prepay fields; repositories set it
   *  post-rehydrate. */
  public void setBatchPickupAddress(String address, Instant now) {
    this.batchPickupAddress = (address == null || address.isBlank()) ? null : address.trim();
    this.updatedAt = now;
  }

  /** Restricts every Stripe Checkout Session of this bot to the given payment method types (e.g.
   *  ["bizum"]). Empty list clears the restriction (Stripe dashboard defaults apply). Values are
   *  Stripe payment-method-type keys, stored lowercase. */
  public void setCheckoutPaymentMethods(List<String> methods, Instant now) {
    Objects.requireNonNull(methods, "methods");
    LinkedHashMap<String, String> deduped = new LinkedHashMap<>();
    for (String m : methods) {
      if (m != null && !m.isBlank()) {
        String key = m.trim().toLowerCase(java.util.Locale.ROOT);
        deduped.putIfAbsent(key, key);
      }
    }
    this.checkoutPaymentMethods.clear();
    this.checkoutPaymentMethods.addAll(deduped.values());
    this.updatedAt = now;
  }

  /** Configures the bot's weekly operating schedule (the days/hours the kitchen is open). When
   *  {@code enabled} the {@code schedule} must name at least one open weekday and a timezone; the
   *  bot must then never offer or confirm any action (order, delivery, pickup) on a day not in the
   *  schedule or outside that day's window. Like the order cutoff it carries its own timezone so it
   *  works independently of reminders. Disabling clears the schedule and reverts to "open always".
   *  Enforced by injecting an imperative directive into the LLM system prompt (see IngestService)
   *  and by skipping closed days in the order/delivery date math (see {@link #nextOpenDay}). */
  public void configureOperatingHours(
      boolean enabled, String timezone, Map<DayOfWeek, DayHours> schedule, Instant now) {
    Map<DayOfWeek, DayHours> cleaned = new EnumMap<>(DayOfWeek.class);
    if (schedule != null) {
      for (Map.Entry<DayOfWeek, DayHours> e : schedule.entrySet()) {
        if (e.getKey() != null && e.getValue() != null) {
          cleaned.put(e.getKey(), e.getValue());
        }
      }
    }
    if (enabled) {
      requireNonBlank(timezone, "timezone");
      if (cleaned.isEmpty()) {
        throw new IllegalArgumentException("operating hours must name at least one open day when enabled");
      }
    }
    if (timezone != null && !timezone.isBlank()) {
      try {
        ZoneId.of(timezone);
      } catch (ZoneRulesException ex) {
        throw new IllegalArgumentException("unknown timezone: " + timezone);
      }
    }
    this.operatingHoursEnabled = enabled;
    this.operatingHoursTimezone = (timezone == null || timezone.isBlank()) ? null : timezone;
    this.operatingHours.clear();
    this.operatingHours.putAll(cleaned);
    this.updatedAt = now;
  }

  /** Configures a temporary closure. While active the bot stays conversational — it describes the
   *  catalog and takes order details — but must not promise fulfilment before
   *  {@link VacationWindow#returnDate()} and must not take payment. Enforced three ways: the
   *  window feeds {@link #nextOpenDay}/{@link #isOpenAt} (so every existing consumer of "when can
   *  we serve" shifts with it), the ingest services inject a directive built from it, and the
   *  checkout tools hard-refuse. Disabling clears the window.
   *
   *  <p>A blank {@code timezone} inherits the bot's operating-hours zone, then the order cutoff's,
   *  then the daily reminder's. Kept here rather than in the use case so every write path — REST,
   *  the automation catalog, rehydration, tests — inherits identically, and because the fallback
   *  chain is bot state this entity already owns. */
  public void configureVacationMode(
      boolean enabled,
      LocalDate start,
      LocalDate end,
      String timezone,
      String note,
      Instant now) {
    if (!enabled) {
      this.vacationEnabled = false;
      this.vacation = null;
      this.updatedAt = now;
      return;
    }
    if (start == null || end == null) {
      throw new IllegalArgumentException("vacation needs a start and an end date when enabled");
    }
    // A blank timezone inherits the bot's existing business zone. Two reasons, in order of
    // weight: the closure is then resolved on the SAME clock isOpenAt/nextOpenDay and the cutoff
    // already use, so the two can't disagree at a day boundary; and it spares the owner
    // hand-typing an IANA id, since TIMEZONE config fields render as a plain text box. With no
    // feature zone configured it inherits the bot's own business timezone (V104).
    String effectiveTimezone = (timezone == null || timezone.isBlank())
        ? operatingHoursTimezone().or(this::orderCutoffTimezone).or(this::dailyReminderTimezone)
            .orElse(this.timezone)
        : timezone;
    requireNonBlank(effectiveTimezone, "timezone");
    ZoneId zone;
    try {
      zone = ZoneId.of(effectiveTimezone);
    } catch (DateTimeException ex) {
      throw new IllegalArgumentException("unknown timezone: " + effectiveTimezone);
    }
    this.vacation = new VacationWindow(start, end, zone, note);
    this.vacationEnabled = true;
    this.updatedAt = now;
  }

  public boolean vacationEnabled() {
    return vacationEnabled;
  }

  public Optional<VacationWindow> vacation() {
    return vacationEnabled ? Optional.ofNullable(vacation) : Optional.empty();
  }

  public void configureOwnerAlerts(boolean enabled, OwnerAlertScope scope, Instant now) {
    this.ownerAlertsEnabled = enabled;
    this.ownerAlertsScope = Objects.requireNonNull(scope, "scope");
    this.updatedAt = Objects.requireNonNull(now, "now");
  }

  public boolean ownerAlertsEnabled() { return ownerAlertsEnabled; }

  public OwnerAlertScope ownerAlertsScope() { return ownerAlertsScope; }

  /** Repository-only setter, kept out of {@link #rehydrate}'s signature like the other
   *  later-added fields. */
  public void setOwnerAlerts(boolean enabled, OwnerAlertScope scope) {
    this.ownerAlertsEnabled = enabled;
    this.ownerAlertsScope = scope == null ? OwnerAlertScope.ALL : scope;
  }

  /** True when {@code now} falls inside an enabled closure, resolved in the window's own zone. */
  public boolean onVacationAt(Instant now) {
    Objects.requireNonNull(now, "now");
    if (!vacationEnabled || vacation == null) {
      return false;
    }
    return vacation.isActiveOn(now.atZone(vacation.zone()).toLocalDate());
  }

  /** True when the kitchen is open on {@code day}. An unconfigured bot is open every day. */
  public boolean isOpenOn(DayOfWeek day) {
    Objects.requireNonNull(day, "day");
    return !operatingHoursEnabled || operatingHours.containsKey(day);
  }

  /** True when the kitchen is open at the given bot-local date-time: not inside an active vacation
   *  closure, and — if operating hours are configured — within a scheduled day's window. An
   *  unconfigured bot with no active closure is always open. */
  public boolean isOpenAt(LocalDateTime localDateTime) {
    Objects.requireNonNull(localDateTime, "localDateTime");
    if (vacationEnabled && vacation != null && vacation.isActiveOn(localDateTime.toLocalDate())) {
      return false;
    }
    if (!operatingHoursEnabled) {
      return true;
    }
    DayHours hours = operatingHours.get(localDateTime.getDayOfWeek());
    return hours != null && hours.contains(localDateTime.toLocalTime());
  }

  /** The first open day on or after {@code from}: past any active closure, then past any closed
   *  weekday — and the two checks are re-applied to each other's output, because a closure's
   *  {@link VacationWindow#returnDate()} can itself land on a closed weekday, or (the inverse,
   *  and the case a naive "jump once, then walk the grid" gets wrong) the weekly walk can step
   *  a {@code from} that started outside the window INTO it, e.g. the Saturday right before a
   *  Monday-start closure. Every candidate is therefore vacation-checked before it is accepted.
   *  With {@link #vacationEnabled} false the vacation branch never fires and this degrades to the
   *  plain weekly walk. Bounded at 14 iterations — a single configured window can only trigger
   *  one jump, so one jump plus at most 7 weekday skips never comes close to exhausting it; the
   *  {@code return candidate} after the loop is a defensive fallback that should be unreachable. */
  public LocalDate nextOpenDay(LocalDate from) {
    Objects.requireNonNull(from, "from");
    LocalDate candidate = from;
    for (int i = 0; i < 14; i++) {
      if (vacationEnabled && vacation != null && vacation.isActiveOn(candidate)) {
        candidate = vacation.returnDate();
        continue;
      }
      if (!operatingHoursEnabled || operatingHours.containsKey(candidate.getDayOfWeek())) {
        return candidate;
      }
      candidate = candidate.plusDays(1);
    }
    return candidate;
  }

  /** Sets the bot's provisioned capability keys (platform/admin action — see
   *  {@link #CAPABILITY_FOOD_ORDERING}). Deduplicated, order-preserving. */
  public void setCapabilities(List<String> capabilities, Instant now) {
    Objects.requireNonNull(capabilities, "capabilities");
    LinkedHashMap<String, String> deduped = new LinkedHashMap<>();
    for (String c : capabilities) {
      if (c != null && !c.isBlank()) {
        deduped.putIfAbsent(c.trim(), c.trim());
      }
    }
    this.capabilities.clear();
    this.capabilities.addAll(deduped.values());
    this.updatedAt = now;
  }

  public boolean hasCapability(String capability) {
    return capabilities.contains(capability);
  }

  /** Guards a capability-gated mutation: throws {@link CapabilityNotProvisionedException} when the
   *  bot has not been provisioned with {@code capability}. */
  private void requireCapability(String capability) {
    if (!hasCapability(capability)) {
      throw new CapabilityNotProvisionedException(id, capability);
    }
  }

  // ── Reply eligibility (used by webhook ingestion) ─────────────────────────

  public boolean shouldReplyTo(boolean fromMe, E164Phone sender) {
    return switch (replyMode) {
      case ALL -> true;
      case SELF_ONLY -> fromMe;
      case WHITELIST -> fromMe || whitelist.contains(sender);
    };
  }

  // ── Accessors ──────────────────────────────────────────────────────────────

  public BotId id() { return id; }
  public UserId ownerId() { return ownerId; }
  public String name() { return name; }
  public String personality() { return personality; }
  public Optional<String> avatarUrl() { return Optional.ofNullable(avatarUrl); }

  public Optional<AssistantPetColor> avatarPet() {
    return Optional.ofNullable(avatarLook).map(PetLook::color);
  }

  public Optional<PetLook> avatarLook() { return Optional.ofNullable(avatarLook); }
  public Optional<BrandColors> brandColors() { return Optional.ofNullable(brandColors); }
  public Optional<String> whatsappPhoneNumberId() { return Optional.ofNullable(whatsappPhoneNumberId); }
  public Optional<String> whatsappNumber() { return Optional.ofNullable(whatsappNumber); }
  public Optional<String> whatsappRegisterPin() { return Optional.ofNullable(whatsappRegisterPin); }
  public Optional<String> whatsappBusinessAccountId() {
    return Optional.ofNullable(whatsappBusinessAccountId);
  }
  public boolean isCoexistence() { return coexistence; }
  public boolean phoneContactsSync() { return phoneContactsSync; }
  public boolean inboundRelayOnly() { return inboundRelayOnly; }
  public Optional<Instant> phoneContactsSyncedAt() { return Optional.ofNullable(phoneContactsSyncedAt); }
  public Optional<String> instagramUserId() { return Optional.ofNullable(instagramUserId); }
  public Optional<String> instagramUsername() { return Optional.ofNullable(instagramUsername); }
  public Optional<String> instagramAccessToken() { return Optional.ofNullable(instagramAccessToken); }
  public Optional<Instant> instagramTokenExpiresAt() {
    return Optional.ofNullable(instagramTokenExpiresAt);
  }
  public Optional<Instant> instagramConnectedAt() {
    return Optional.ofNullable(instagramConnectedAt);
  }
  public BotStatus status() { return status; }
  public ReplyMode replyMode() { return replyMode; }
  public List<E164Phone> whitelist() { return List.copyOf(whitelist); }
  /** Hostnames the customer prompt may {@code web_search}: the business website's host, when
   *  the profile has one. The separate Knowledge URLs list was folded into the business
   *  website (V106), so this is the only source. */
  public List<String> knowledgeHostnames() {
    return businessProfile.websiteHost().stream().toList();
  }
  public Optional<Integer> dailyMessageLimit() { return Optional.ofNullable(dailyMessageLimit); }
  public String language() { return language; }
  /** The business timezone as configured (IANA id). See {@link #zone()} for the ZoneId. */
  public String timezone() { return timezone; }
  public BusinessProfile businessProfile() { return businessProfile; }
  public WebsiteKnowledge websiteKnowledge() { return websiteKnowledge; }
  /** The business clock. The terminal fallback of every zone chain — replaces the UTC default
   *  that shifted a Spanish bot two hours (prod, 2026-09-02). */
  public ZoneId zone() { return ZoneId.of(timezone); }
  public BotCategory category() { return category; }
  public Optional<Email> notificationEmail() { return Optional.ofNullable(notificationEmail); }
  public List<Email> emailAllowlist() { return List.copyOf(emailAllowlist); }
  public boolean dailyReminderEnabled() { return dailyReminderEnabled; }
  public Optional<String> dailyReminderTimezone() { return Optional.ofNullable(dailyReminderTimezone); }
  public Optional<String> dailyReminderInstruction() { return Optional.ofNullable(dailyReminderInstruction); }
  public Optional<String> dailyReminderTemplateName() { return Optional.ofNullable(dailyReminderTemplateName); }
  public Optional<String> dailyReminderTemplateLanguage() {
    return Optional.ofNullable(dailyReminderTemplateLanguage);
  }
  public List<String> dailyReminderTemplateParams() { return List.copyOf(dailyReminderTemplateParams); }
  public Optional<String> dailyReminderFeedUrl() { return Optional.ofNullable(dailyReminderFeedUrl); }
  public Map<DayOfWeek, String> dailyReminderWeeklyValues() {
    return new EnumMap<>(dailyReminderWeeklyValues);
  }
  public Map<LocalDate, String> dailyReminderDateOverrides() {
    return new LinkedHashMap<>(dailyReminderDateOverrides);
  }
  public Map<DayOfWeek, Long> dailyReminderWeeklyPriceMinor() {
    return new EnumMap<>(dailyReminderWeeklyPriceMinor);
  }
  public Map<LocalDate, Long> dailyReminderDatePriceOverrides() {
    return new LinkedHashMap<>(dailyReminderDatePriceOverrides);
  }
  public boolean orderCutoffEnabled() { return orderCutoffEnabled; }
  public Optional<Integer> orderCutoffHour() { return Optional.ofNullable(orderCutoffHour); }
  public Optional<Integer> orderCutoffMinute() { return Optional.ofNullable(orderCutoffMinute); }
  public Optional<String> orderCutoffTimezone() { return Optional.ofNullable(orderCutoffTimezone); }
  public boolean batchPreorderEnabled() { return batchPreorderEnabled; }
  public int batchMinRations() { return batchMinRations; }
  /** True only when the pay-first flag is on AND a ración price exists — a half-configured bot
   *  behaves as the classic pay-at-delivery model rather than producing broken checkouts. */
  public boolean batchPrepayEnabled() { return batchPrepayEnabled && batchPrepayPriceMinor != null; }
  public Optional<Long> batchPrepayPriceMinor() { return Optional.ofNullable(batchPrepayPriceMinor); }
  public Optional<Long> batchPrepayDeliveryFeeMinor() {
    return Optional.ofNullable(batchPrepayDeliveryFeeMinor);
  }
  public Optional<String> batchPickupAddress() { return Optional.ofNullable(batchPickupAddress); }
  public List<String> checkoutPaymentMethods() { return List.copyOf(checkoutPaymentMethods); }
  public boolean operatingHoursEnabled() { return operatingHoursEnabled; }
  public Optional<String> operatingHoursTimezone() { return Optional.ofNullable(operatingHoursTimezone); }
  public Map<DayOfWeek, DayHours> operatingHours() { return new EnumMap<>(operatingHours); }
  public boolean appointmentRemindersEnabled() { return appointmentRemindersEnabled; }
  public int appointmentReminderLeadHours() {
    return appointmentReminderLeadHours == null
        ? DEFAULT_APPOINTMENT_LEAD_HOURS : appointmentReminderLeadHours;
  }
  /** The raw configured lead, empty when the owner never picked one (persistence round-trips this
   *  so the {@link #DEFAULT_APPOINTMENT_LEAD_HOURS} fallback is never materialised). */
  public Optional<Integer> appointmentReminderLeadHoursConfigured() {
    return Optional.ofNullable(appointmentReminderLeadHours);
  }
  public Optional<String> appointmentTemplateName() {
    return Optional.ofNullable(appointmentTemplateName);
  }
  public Optional<String> appointmentTemplateLanguage() {
    return Optional.ofNullable(appointmentTemplateLanguage);
  }
  public List<String> appointmentTemplateParams() { return List.copyOf(appointmentTemplateParams); }
  public List<String> capabilities() { return List.copyOf(capabilities); }
  public Instant createdAt() { return createdAt; }
  public Instant updatedAt() { return updatedAt; }

  private static String requireNonBlank(String value, String field) {
    if (value == null || value.isBlank()) {
      throw new IllegalArgumentException(field + " must not be blank");
    }
    return value;
  }
}
