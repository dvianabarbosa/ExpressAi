package com.expressai.web.bot;

import com.expressai.application.port.out.CalendarGateway;
import com.expressai.application.service.support.GoogleTools;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.valuetype.BrandColors;
import com.expressai.domain.entity.Integration;
import com.expressai.domain.enums.AssistantPetColor;
import com.expressai.domain.enums.AssistantPetGlasses;
import com.expressai.domain.enums.AssistantPetHair;
import com.expressai.domain.enums.AssistantPetHairColor;
import com.expressai.domain.enums.BotStatus;
import com.expressai.domain.enums.IntegrationType;
import com.expressai.domain.enums.ReplyMode;
import com.expressai.domain.valuetype.DayHours;
import com.expressai.domain.valuetype.E164Phone;
import com.expressai.domain.valuetype.Email;
import com.expressai.domain.valuetype.PetLook;
import com.expressai.domain.valuetype.ReferralCampaignSettings;
import com.expressai.domain.valuetype.VoiceCallSettings;
import jakarta.validation.constraints.NotBlank;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

public final class BotDtos {

  private BotDtos() {}

  /** Creates a draft bot (name/personality/avatar). The WhatsApp number is attached afterwards via
   *  Coexistence onboarding ({@code POST /api/whatsapp/coexistence/onboard}), so it is not part of
   *  creation. */
  public record CreateBotRequest(
      @NotBlank String name,
      @NotBlank String personality,
      String avatarUrl,
      // Pet colour id (green, sky, …); when set, avatarUrl must be the JPEG render of that pet.
      String avatarMascot,
      // The rest of the pet look; only valid beside avatarMascot, absent = none.
      String avatarHair,
      String avatarHairColor,
      String avatarGlasses) {}

  public record UpdateBotRequest(
      String name,
      String personality,
      String avatarUrl,
      ReplyMode replyMode,
      List<String> whitelistNumbers,
      Integer dailyMessageLimit,
      String language,
      String timezone,
      String notificationEmail,
      List<String> emailAllowlist,
      String whatsappBusinessAccountId,
      String category,
      // Brand palette for generated creatives. All three together set it; all three blank clears
      // it; a partial trio is a 400 — half a palette renders as broken derived tones.
      String brandBackground,
      String brandText,
      String brandAccent,
      // Business profile (V105). Absent = unchanged, "" = clear, value = set — merged with the
      // current profile in the controller so a form may post a single field.
      String businessWebsite,
      String businessDescription,
      String businessStreet,
      String businessCity,
      String businessPostalCode,
      String businessPhone,
      String businessInstagram,
      String businessMapsUrl,
      // Pet colour id. Set = the pet becomes the avatar and avatarUrl must carry its JPEG render;
      // absent = unchanged. A photo or removal through avatarUrl alone clears the pet.
      String avatarMascot,
      // The rest of the pet look. With avatarMascot they are the whole look (absent = none);
      // without it they are a 400.
      String avatarHair,
      String avatarHairColor,
      String avatarGlasses) {}

  /**
   * Bot summary. Catalog ownership is not embedded here anymore — fetch the bot's catalog asset
   * separately via {@code GET /api/bots/{id}/assets/catalog}. This keeps Bot responses cheap (no
   * extra lookup) and matches the new model where catalog is a distinct asset row, not a scalar
   * field on the bot.
   */
  public record BotResponse(
      String id,
      String name,
      String personality,
      String avatarUrl,
      String avatarMascot,
      String avatarHair,
      String avatarHairColor,
      String avatarGlasses,
      String whatsappPhoneNumberId,
      String whatsappNumber,
      String whatsappBusinessAccountId,
      boolean coexistence,
      BotStatus status,
      ReplyMode replyMode,
      List<String> whitelistNumbers,
      Integer dailyMessageLimit,
      String language,
      String timezone,
      String notificationEmail,
      List<String> emailAllowlist,
      boolean dailyReminderEnabled,
      String dailyReminderTimezone,
      String dailyReminderInstruction,
      String dailyReminderTemplateName,
      String dailyReminderTemplateLanguage,
      List<String> dailyReminderTemplateParams,
      String dailyReminderFeedUrl,
      List<WeeklyValueDto> dailyReminderWeeklyValues,
      List<DateOverrideDto> dailyReminderDateOverrides,
      boolean orderCutoffEnabled,
      Integer orderCutoffHour,
      Integer orderCutoffMinute,
      String orderCutoffTimezone,
      boolean batchPreorderEnabled,
      int batchMinRations,
      boolean operatingHoursEnabled,
      String operatingHoursTimezone,
      List<DayHoursDto> operatingHours,
      ReferralCampaignSettings referralCampaign,
      VoiceCallSettingsDto voiceCalls,
      List<String> capabilities,
      String category,
      boolean instagramConnected,
      String instagramUsername,
      Instant instagramTokenExpiresAt,
      String brandBackground,
      String brandText,
      String brandAccent,
      String businessWebsite,
      String businessDescription,
      String businessStreet,
      String businessCity,
      String businessPostalCode,
      String businessPhone,
      String businessInstagram,
      String businessMapsUrl,
      String websiteKnowledgeStatus,
      String websiteKnowledge,
      Instant websiteFetchedAt,
      String websiteFetchError,
      String voicemailStatus,
      String voicemailMediaId,
      String voicemailScript,
      Instant voicemailConfiguredAt,
      String voicemailError,
      Instant createdAt,
      Instant updatedAt,
      int ownerUnread,
      boolean ownerThreadStarted,
      // Google tools (assistant-connects-google). Filled only by GET /api/bots/{id}; the other
      // responses leave them false/null and the page never reads them from there.
      boolean googleCalendarConnected,
      boolean gmailConnected,
      String emailSender,
      String emailSenderAddress) {

    public static BotResponse from(Bot bot) {
      return from(bot, 0, true);
    }

    /** @param ownerUnread assistant posts the owner has not read on the dashboard thread
     *  @param ownerThreadStarted the owner thread holds a message other than the assistant's
     *         greeting. The responses that do not look it up say true: the page only uses it to
     *         pick its first mode, and "started" keeps the mode it always had. */
    public static BotResponse from(Bot bot, int ownerUnread, boolean ownerThreadStarted) {
      return from(bot, ownerUnread, ownerThreadStarted, null);
    }

    /** @param google what Google and the mailbox give the assistant; null = not looked up.
     *  {@code emailSender} is {@code GMAIL}, {@code MAILBOX} or null (nothing sends email);
     *  {@code emailSenderAddress} names the mailbox when it is {@code MAILBOX}. */
    public static BotResponse from(
        Bot bot, int ownerUnread, boolean ownerThreadStarted, GoogleTools google) {
      return new BotResponse(
          bot.id().value(),
          bot.name(),
          bot.personality(),
          bot.avatarUrl().orElse(null),
          bot.avatarPet().map(AssistantPetColor::id).orElse(null),
          bot.avatarLook().map(PetLook::hair).map(AssistantPetHair::id).orElse(null),
          bot.avatarLook().map(PetLook::hairColor).map(AssistantPetHairColor::id).orElse(null),
          bot.avatarLook().map(PetLook::glasses).map(AssistantPetGlasses::id).orElse(null),
          bot.whatsappPhoneNumberId().orElse(null),
          bot.whatsappNumber().orElse(null),
          bot.whatsappBusinessAccountId().orElse(null),
          bot.isCoexistence(),
          bot.status(),
          bot.replyMode(),
          bot.whitelist().stream().map(E164Phone::value).toList(),
          bot.dailyMessageLimit().orElse(null),
          bot.language(),
          bot.timezone(),
          bot.notificationEmail().map(Email::value).orElse(null),
          bot.emailAllowlist().stream().map(Email::value).toList(),
          bot.dailyReminderEnabled(),
          bot.dailyReminderTimezone().orElse(null),
          bot.dailyReminderInstruction().orElse(null),
          bot.dailyReminderTemplateName().orElse(null),
          bot.dailyReminderTemplateLanguage().orElse(null),
          bot.dailyReminderTemplateParams(),
          bot.dailyReminderFeedUrl().orElse(null),
          toWeeklyValueDtos(bot.dailyReminderWeeklyValues(), bot.dailyReminderWeeklyPriceMinor()),
          toDateOverrideDtos(
              bot.dailyReminderDateOverrides(), bot.dailyReminderDatePriceOverrides()),
          bot.orderCutoffEnabled(),
          bot.orderCutoffHour().orElse(null),
          bot.orderCutoffMinute().orElse(null),
          bot.orderCutoffTimezone().orElse(null),
          bot.batchPreorderEnabled(),
          bot.batchMinRations(),
          bot.operatingHoursEnabled(),
          bot.operatingHoursTimezone().orElse(null),
          toDayDtos(bot.operatingHours()),
          bot.referralCampaign(),
          bot.voiceCalls().map(VoiceCallSettingsDto::from).orElse(null),
          bot.capabilities(),
          bot.category().name(),
          bot.isInstagramConnected(),
          bot.instagramUsername().orElse(null),
          bot.instagramTokenExpiresAt().orElse(null),
          bot.brandColors().map(BrandColors::background).orElse(null),
          bot.brandColors().map(BrandColors::text).orElse(null),
          bot.brandColors().map(BrandColors::accent).orElse(null),
          bot.businessProfile().website(),
          bot.businessProfile().description(),
          bot.businessProfile().street(),
          bot.businessProfile().city(),
          bot.businessProfile().postalCode(),
          bot.businessProfile().phone(),
          bot.businessProfile().instagram(),
          bot.businessProfile().mapsUrl(),
          bot.websiteKnowledge().status() == null ? null : bot.websiteKnowledge().status().name(),
          bot.websiteKnowledge().brief(),
          bot.websiteKnowledge().fetchedAt(),
          bot.websiteKnowledge().error(),
          bot.voicemail().status() == null ? null : bot.voicemail().status().name(),
          bot.voicemail().mediaId(),
          bot.voicemail().script(),
          bot.voicemail().configuredAt(),
          bot.voicemail().error(),
          bot.createdAt(),
          bot.updatedAt(),
          ownerUnread,
          ownerThreadStarted,
          google != null && google.calendarConnected(),
          google != null && google.gmailConnected(),
          google == null || google.sender() == GoogleTools.Sender.NONE
              ? null : google.sender().name(),
          google == null ? null : google.mailbox());
    }
  }

  /** One weekday's open window in API form: {@code day} = {@link DayOfWeek} name, {@code open}/
   *  {@code close} = {@code "HH:mm"}. */
  public record DayHoursDto(String day, String open, String close) {}

  public record OperatingHoursRequest(
      boolean enabled, String timezone, List<DayHoursDto> days) {}

  /** Maps the API day list to the domain schedule. Skips malformed/empty rows; the domain mutator
   *  enforces the "at least one open day when enabled" invariant. */
  public static Map<DayOfWeek, DayHours> toSchedule(List<DayHoursDto> days) {
    Map<DayOfWeek, DayHours> out = new EnumMap<>(DayOfWeek.class);
    if (days == null) return out;
    for (DayHoursDto d : days) {
      if (d == null || d.day() == null || d.open() == null || d.close() == null
          || d.open().isBlank() || d.close().isBlank()) {
        continue;
      }
      out.put(
          DayOfWeek.valueOf(d.day().trim().toUpperCase(java.util.Locale.ROOT)),
          new DayHours(LocalTime.parse(d.open().trim()), LocalTime.parse(d.close().trim())));
    }
    return out;
  }

  private static List<DayHoursDto> toDayDtos(Map<DayOfWeek, DayHours> schedule) {
    List<DayHoursDto> out = new ArrayList<>();
    if (schedule == null) return out;
    for (DayOfWeek d : DayOfWeek.values()) {
      DayHours h = schedule.get(d);
      if (h != null) {
        out.add(new DayHoursDto(d.name(), h.open().toString(), h.close().toString()));
      }
    }
    return out;
  }

  /** One weekday's value in API form: {@code day} = {@link DayOfWeek} name, {@code value} =
   *  that day's reminder value (e.g. the dish), {@code priceMinor} = optional per-ración price in
   *  EUR cents for the pay-first batch flow (null = use the bot's flat price). */
  public record WeeklyValueDto(String day, String value, Long priceMinor) {}

  /** One per-date value override in API form: {@code date} = ISO date, {@code value} = that date's
   *  reminder value (wins over the weekly rotation), {@code priceMinor} = optional per-ración price
   *  in EUR cents (null = fall back to the weekday/flat price). */
  public record DateOverrideDto(String date, String value, Long priceMinor) {}

  /** Maps the API weekly-values list to the domain map. Skips rows missing a day or a value. */
  public static Map<DayOfWeek, String> toWeeklyValues(List<WeeklyValueDto> days) {
    Map<DayOfWeek, String> out = new EnumMap<>(DayOfWeek.class);
    if (days == null) return out;
    for (WeeklyValueDto d : days) {
      if (d == null || d.day() == null || d.value() == null || d.value().isBlank()) continue;
      out.put(DayOfWeek.valueOf(d.day().trim().toUpperCase(java.util.Locale.ROOT)), d.value().trim());
    }
    return out;
  }

  /** Per-weekday prices from the API list. Only rows with both a day and a non-null price count —
   *  the domain setter validates the amount. */
  public static Map<DayOfWeek, Long> toWeeklyValuePrices(List<WeeklyValueDto> days) {
    Map<DayOfWeek, Long> out = new EnumMap<>(DayOfWeek.class);
    if (days == null) return out;
    for (WeeklyValueDto d : days) {
      if (d == null || d.day() == null || d.priceMinor() == null
          || d.value() == null || d.value().isBlank()) {
        continue;
      }
      out.put(DayOfWeek.valueOf(d.day().trim().toUpperCase(java.util.Locale.ROOT)), d.priceMinor());
    }
    return out;
  }

  /** Maps the API override list to the domain map. Skips rows missing a date or a value. */
  public static Map<LocalDate, String> toDateOverrides(List<DateOverrideDto> overrides) {
    Map<LocalDate, String> out = new LinkedHashMap<>();
    if (overrides == null) return out;
    for (DateOverrideDto o : overrides) {
      if (o == null || o.date() == null || o.date().isBlank()
          || o.value() == null || o.value().isBlank()) {
        continue;
      }
      out.put(LocalDate.parse(o.date().trim()), o.value().trim());
    }
    return out;
  }

  /** Per-date price overrides from the API list. Only rows with a date, a value and a non-null
   *  price count. */
  public static Map<LocalDate, Long> toDateOverridePrices(List<DateOverrideDto> overrides) {
    Map<LocalDate, Long> out = new LinkedHashMap<>();
    if (overrides == null) return out;
    for (DateOverrideDto o : overrides) {
      if (o == null || o.date() == null || o.date().isBlank() || o.priceMinor() == null
          || o.value() == null || o.value().isBlank()) {
        continue;
      }
      out.put(LocalDate.parse(o.date().trim()), o.priceMinor());
    }
    return out;
  }

  private static List<WeeklyValueDto> toWeeklyValueDtos(
      Map<DayOfWeek, String> menu, Map<DayOfWeek, Long> prices) {
    List<WeeklyValueDto> out = new ArrayList<>();
    if (menu == null) return out;
    for (DayOfWeek d : DayOfWeek.values()) {
      String v = menu.get(d);
      if (v != null) {
        out.add(new WeeklyValueDto(d.name(), v, prices == null ? null : prices.get(d)));
      }
    }
    return out;
  }

  private static List<DateOverrideDto> toDateOverrideDtos(
      Map<LocalDate, String> overrides, Map<LocalDate, Long> prices) {
    List<DateOverrideDto> out = new ArrayList<>();
    if (overrides == null) return out;
    overrides.forEach((date, value) -> out.add(
        new DateOverrideDto(date.toString(), value, prices == null ? null : prices.get(date))));
    return out;
  }

  public record DailyReminderRequest(
      boolean enabled,
      String timezone,
      String instruction,
      String templateName,
      String templateLanguage,
      List<String> templateParams,
      String feedUrl,
      List<WeeklyValueDto> weeklyValues,
      List<DateOverrideDto> dateOverrides) {}

  public record OrderCutoffRequest(
      boolean enabled,
      Integer hour,
      Integer minute,
      String timezone) {}

  /** Pay-first fields are optional: null leaves the bot's stored value unchanged. */
  public record BatchPreorderRequest(
      boolean enabled,
      Integer minRations,
      Boolean prepayEnabled,
      Long prepayPriceMinor,
      Long prepayDeliveryFeeMinor,
      java.util.List<String> checkoutPaymentMethods) {}

  /** Referral campaign config from the Automations panel. Defaults applied here keep partial
   *  payloads valid before the domain value object re-validates. */
  public record ReferralCampaignRequest(
      boolean enabled,
      int refereeDiscountPercent,
      int referrerRewardPercent,
      int referrerRewardCapPerMonth,
      int maxNewReferralsPerDay,
      String referrerRewardTemplate,
      boolean reminderMilestoneEnabled,
      int reminderMilestoneSize,
      String milestoneRewardLabel,
      String milestoneRequiredPhonePrefix,
      String milestoneRewardTemplate) {}

  /** Wire form of {@link VoiceCallSettings}: {@code transferDays} are {@link DayOfWeek} names,
   *  {@code transferFrom}/{@code transferTo} are {@code "HH:mm"} (seconds dropped — the settings
   *  panel only offers minute precision). */
  public record VoiceCallSettingsDto(
      boolean enabled,
      String greetingName,
      String transferNumber,
      List<String> transferDays,
      String transferFrom,
      String transferTo) {

    public static VoiceCallSettingsDto from(VoiceCallSettings s) {
      return new VoiceCallSettingsDto(
          s.enabled(),
          s.greetingName(),
          s.transferNumber(),
          s.transferDays().stream().map(Enum::name).toList(),
          s.transferFrom().toString(),
          s.transferTo().toString());
    }
  }

  public record VoiceCallsRequest(
      boolean enabled,
      String greetingName,
      String transferNumber,
      List<String> transferDays,
      String transferFrom,
      String transferTo) {}

  /** Maps the API request to the domain settings. A transfer window is only optional while no
   *  transfer number is set (transfer can never fire regardless of window, so a blank/missing
   *  window defaults harmlessly to the full day). Once a transfer number IS set, a complete window
   *  is mandatory — silently defaulting it to 00:00-23:59 would let the agent offer to ring the
   *  owner's mobile at 4am, exactly the outcome {@link VoiceCallSettings}'s own javadoc says this
   *  window exists to prevent. */
  public static VoiceCallSettings toVoiceCallSettings(VoiceCallsRequest r) {
    boolean transferNumberSet = r.transferNumber() != null && !r.transferNumber().isBlank();
    boolean windowComplete = r.transferFrom() != null && !r.transferFrom().isBlank()
        && r.transferTo() != null && !r.transferTo().isBlank();
    if (transferNumberSet && !windowComplete) {
      throw new IllegalArgumentException(
          "transferFrom and transferTo are required when transferNumber is set");
    }
    Set<DayOfWeek> days = r.transferDays() == null
        ? Set.of()
        : r.transferDays().stream()
            .map(d -> DayOfWeek.valueOf(d.trim().toUpperCase(Locale.ROOT)))
            .collect(Collectors.toCollection(LinkedHashSet::new));
    return new VoiceCallSettings(
        r.enabled(),
        r.greetingName(),
        r.transferNumber(),
        days,
        parseTimeOrDefault(r.transferFrom(), LocalTime.MIDNIGHT),
        parseTimeOrDefault(r.transferTo(), LocalTime.of(23, 59)));
  }

  private static LocalTime parseTimeOrDefault(String value, LocalTime fallback) {
    return value == null || value.isBlank() ? fallback : LocalTime.parse(value.trim());
  }

  public record BroadcastResultResponse(int totalContacts, int sent) {}

  public record ManualOrderRequest(Integer rations, String note) {}

  public record ManualOrderResponse(
      String id,
      java.time.LocalDate serviceDate,
      int rations,
      String note,
      java.time.Instant createdAt) {

    public static ManualOrderResponse from(com.expressai.domain.entity.DailyManualOrder o) {
      return new ManualOrderResponse(
          o.id().value(), o.serviceDate(), o.rations(), o.note().orElse(null), o.createdAt());
    }
  }

  public record BatchPreorderStatusResponse(
      java.time.LocalDate serviceDate,
      int totalRations,
      int pledgeCount,
      int minRations,
      boolean kitchenOpen,
      boolean settled,
      boolean decisionPending,
      java.time.LocalDate decisionDate) {

    public static BatchPreorderStatusResponse from(
        com.expressai.application.port.in.GetBatchPreorderStatusUseCase.Status status) {
      return new BatchPreorderStatusResponse(
          status.serviceDate(),
          status.totalRations(),
          status.pledgeCount(),
          status.minRations(),
          status.kitchenOpen(),
          status.settled(),
          status.decisionPending(),
          status.decisionDate());
    }
  }

  /** Owner verdict on a pay-first day that missed the minimum with paid orders. */
  public record BatchDecisionRequest(java.time.LocalDate serviceDate, boolean cook) {}

  public record BatchDecisionResponse(
      boolean cooked, int notified, int refundsIssued, int refundsFailed) {}

  public record DailyReminderSubscribersResponse(int count) {}

  /** {@code calendarId}/{@code calendarName}: GOOGLE_CALENDAR only — the calendar the bot reads
   *  and writes; null = the account's primary calendar (every pre-picker connection). */
  public record IntegrationResponse(
      String id, String botId, IntegrationType type, boolean enabled, boolean imapEnabled,
      String calendarId, String calendarName) {

    public static IntegrationResponse from(Integration integration) {
      return new IntegrationResponse(
          integration.id().value(),
          integration.botId().value(),
          integration.type(),
          integration.isEnabled(),
          integration.imapEndpoint().isPresent(),
          integration.calendarId().orElse(null),
          integration.calendarName().orElse(null));
    }
  }

  /** One calendar of the connected Google account the bot could use (writable ones only). */
  public record CalendarSummaryResponse(String id, String name, boolean primary) {
    public static CalendarSummaryResponse from(CalendarGateway.CalendarSummary summary) {
      return new CalendarSummaryResponse(summary.id(), summary.name(), summary.primary());
    }
  }

  public record ChooseCalendarRequest(@NotBlank String calendarId) {}

  public record IntegrationToggleRequest(
      IntegrationType type,
      boolean enabled) {}

  /** Credentials to connect a generic SMTP (send-only) email account for a bot. */
  public record SmtpConnectRequest(
      @NotBlank String host,
      int port,
      @NotBlank String username,
      @NotBlank String password,
      String fromAddress,
      @NotBlank String security,
      String imapHost,
      Integer imapPort,
      String imapSecurity) {}

  /** Enables inbox reading on an already-connected app-password email account. The IMAP login
   *  reuses the stored SMTP username/password, so no secret travels here. */
  public record ImapEnableRequest(
      @NotBlank String imapHost, int imapPort, @NotBlank String imapSecurity) {}

  /** Trailing-7-day activity vs the previous 7 days; change fields are null without a baseline. */
  public record BotMetricsResponse(
      String botId,
      long newCustomers,
      Double newCustomersChangePct,
      long activeCustomers,
      Double activeCustomersChangePct,
      Double botHandledPct,
      Double botHandledChangePts,
      long pausedConversations) {

    public static BotMetricsResponse from(
        com.expressai.application.port.in.GetBotMetricsUseCase.BotMetrics m) {
      return new BotMetricsResponse(
          m.botId().value(),
          m.newCustomers(),
          m.newCustomersChangePct(),
          m.activeCustomers(),
          m.activeCustomersChangePct(),
          m.botHandledPct(),
          m.botHandledChangePts(),
          m.pausedConversations());
    }
  }
}
