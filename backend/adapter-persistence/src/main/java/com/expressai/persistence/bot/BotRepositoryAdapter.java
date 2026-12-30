package com.expressai.persistence.bot;

import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.SecretCipher;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.enums.AssistantPetColor;
import com.expressai.domain.enums.AssistantPetGlasses;
import com.expressai.domain.enums.AssistantPetHair;
import com.expressai.domain.enums.AssistantPetHairColor;
import com.expressai.domain.enums.BotCategory;
import com.expressai.domain.enums.BotStatus;
import com.expressai.domain.enums.OwnerAlertScope;
import com.expressai.domain.enums.VoicemailStatus;
import com.expressai.domain.enums.WebsiteKnowledgeStatus;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.DayHours;
import com.expressai.domain.valuetype.BrandColors;
import com.expressai.domain.valuetype.BusinessProfile;
import com.expressai.domain.valuetype.E164Phone;
import com.expressai.domain.valuetype.Email;
import com.expressai.domain.valuetype.PetLook;
import com.expressai.domain.valuetype.VacationWindow;
import com.expressai.domain.valuetype.VoicemailProvisioning;
import com.expressai.domain.valuetype.WebsiteKnowledge;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class BotRepositoryAdapter implements BotRepository {

  private final JpaBotRepository jpa;
  private final SecretCipher cipher;

  public BotRepositoryAdapter(JpaBotRepository jpa, SecretCipher cipher) {
    this.jpa = jpa;
    this.cipher = cipher;
  }

  @Override
  public Optional<Bot> findById(BotId id) {
    return jpa.findById(id.value()).map(this::toDomain);
  }

  @Override
  public List<Bot> findByOwner(UserId ownerId) {
    return jpa.findByUserId(ownerId.value()).stream().map(this::toDomain).toList();
  }

  @Override
  public Optional<Bot> findByWhatsappPhoneNumberId(String phoneNumberId) {
    return jpa.findByWhatsappPhoneNumberId(phoneNumberId).map(this::toDomain);
  }

  @Override
  public Optional<Bot> findByWhatsappNumber(String whatsappNumber) {
    return jpa.findByWhatsappNumber(whatsappNumber).map(this::toDomain);
  }

  @Override
  public List<Bot> findUnregisteredWhatsappBots() {
    return jpa
        .findByWhatsappPhoneNumberIdIsNotNullAndWhatsappRegisterPinIsNullAndCoexistenceFalseAndStatusNot(
            BotStatus.CONNECTED)
        .stream()
        .map(this::toDomain)
        .toList();
  }

  @Override
  public List<Bot> findAllWithDailyReminderEnabled() {
    return jpa.findByDailyReminderEnabledTrue().stream()
        .map(this::toDomain)
        .toList();
  }

  @Override
  public List<Bot> findAllWithBatchPreorderEnabled() {
    return jpa.findByBatchPreorderEnabledTrue().stream()
        .map(this::toDomain)
        .toList();
  }

  @Override
  public List<Bot> findAllWithCapability(String capability) {
    return jpa.findByCapability(capability).stream()
        .map(this::toDomain)
        .toList();
  }

  @Override
  public Optional<Bot> findByInstagramUserId(String instagramUserId) {
    return jpa.findByInstagramUserId(instagramUserId).map(this::toDomain);
  }

  @Override
  public List<Bot> findAllInstagramConnected() {
    return jpa.findByInstagramUserIdIsNotNull().stream()
        .map(this::toDomain)
        .toList();
  }

  @Override
  public List<Bot> findWebsiteKnowledgePendingBefore(java.time.Instant cutoff) {
    return jpa.findTop20ByWebsiteKnowledgeStatusAndWebsiteFetchRequestedAtBeforeOrderByWebsiteFetchRequestedAtAsc(
            "PENDING", cutoff)
        .stream().map(this::toDomain).toList();
  }

  @Override
  public List<Bot> findVoicemailAwaitingRunBefore(java.time.Instant cutoff) {
    return jpa.findTop20ByVoicemailStatusInAndVoicemailRequestedAtBeforeOrderByVoicemailRequestedAtAsc(
            java.util.List.of(VoicemailStatus.PENDING.name(), VoicemailStatus.DISABLING.name()),
            cutoff)
        .stream().map(this::toDomain).toList();
  }

  @Override
  public List<Bot> findByWhatsappBusinessAccountId(String wabaId) {
    return jpa.findByWhatsappBusinessAccountId(wabaId).stream()
        .map(this::toDomain)
        .toList();
  }

  @Override
  public List<Bot> findAllWhatsappConnected() {
    return jpa.findByStatusAndWhatsappPhoneNumberIdIsNotNull(BotStatus.CONNECTED).stream()
        .map(this::toDomain)
        .toList();
  }

  @Override
  @Transactional
  public Bot save(Bot bot) {
    if (bot.isPreview()) throw new IllegalArgumentException("Cannot save a preview");
    BotJpaEntity stored = jpa.lockById(bot.id().value()).orElse(null);
    BotJpaEntity row = stored != null ? stored
        : new BotJpaEntity(bot.id().value(), bot.ownerId().value());
    copyToRow(bot, row, stored == null);
    jpa.save(row);
    return bot;
  }

  @Override
  @Transactional(noRollbackFor = com.expressai.domain.exception.PlanLimitExceededException.class)
  public Bot saveDraft(Bot draft, Runnable checkLimit) {
    jpa.lockOwner(draft.ownerId().value());
    checkLimit.run();
    save(draft);
    jpa.flush();
    return draft;
  }

  @Override
  public void delete(BotId id) {
    jpa.deleteById(id.value());
  }

  /** An unknown id in the colour column (hand-edited row, or a colour retired from the frontend)
   *  loads as no pet: the JPEG in avatar_url still shows, and the bot never fails to load. An
   *  unknown or half-set accessory loads as that accessory missing, never as a failure. */
  private static PetLook lookOrNull(BotJpaEntity row) {
    AssistantPetColor color = idOrNull(row.getAvatarMascot(), AssistantPetColor::fromId);
    if (color == null) {
      return null;
    }
    AssistantPetHair hair = idOrNull(row.getAvatarHair(), AssistantPetHair::fromId);
    AssistantPetHairColor hairColor =
        idOrNull(row.getAvatarHairColor(), AssistantPetHairColor::fromId);
    if (hair == null || hairColor == null) {
      hair = null;
      hairColor = null;
    }
    return new PetLook(
        color, hair, hairColor, idOrNull(row.getAvatarGlasses(), AssistantPetGlasses::fromId));
  }

  private static <T> T idOrNull(String id, java.util.function.Function<String, T> parse) {
    if (id == null || id.isBlank()) {
      return null;
    }
    try {
      return parse.apply(id);
    } catch (IllegalArgumentException ex) {
      return null;
    }
  }

  /** Dozens of flows load a bot, do something slow and save it whole. The fields the owner's manager
   *  can change are written only when this copy changed them, so none of those saves can put an
   *  older text back over an approved one. */
  private static void copyManagerEditable(Bot bot, BotJpaEntity row, boolean isNew) {
    if (isNew || bot.edited(Bot.Editable.NAME)) row.setName(bot.name());
    if (isNew || bot.edited(Bot.Editable.PERSONALITY)) row.setPersonality(bot.personality());
    if (isNew || bot.edited(Bot.Editable.LANGUAGE)) row.setLanguage(bot.language());
    if (isNew || bot.edited(Bot.Editable.TIMEZONE)) row.setTimezone(bot.timezone());
    if (isNew || bot.edited(Bot.Editable.BUSINESS_PROFILE)) {
      BusinessProfile profile = bot.businessProfile();
      row.setBusinessWebsite(profile.website());
      row.setBusinessDescription(profile.description());
      row.setBusinessStreet(profile.street());
      row.setBusinessCity(profile.city());
      row.setBusinessPostalCode(profile.postalCode());
      row.setBusinessPhone(profile.phone());
      row.setBusinessInstagram(profile.instagram());
      row.setBusinessMapsUrl(profile.mapsUrl());
    }
    if (isNew || bot.edited(Bot.Editable.WEBSITE_KNOWLEDGE)) {
      WebsiteKnowledge knowledge = bot.websiteKnowledge();
      row.setWebsiteKnowledgeStatus(knowledge.status() == null ? null : knowledge.status().name());
      row.setWebsiteKnowledge(knowledge.brief());
      row.setWebsiteFetchRequestedAt(knowledge.requestedAt());
      row.setWebsiteFetchedAt(knowledge.fetchedAt());
      row.setWebsiteFetchError(knowledge.error());
    }
  }

  private void copyToRow(Bot bot, BotJpaEntity row, boolean isNew) {
    copyManagerEditable(bot, row, isNew);
    row.setAvatarUrl(bot.avatarUrl().orElse(null));
    row.setSupervisorBriefEmail(bot.supervisorBriefEmail());
    row.setSupervisorUrgentEmail(bot.supervisorUrgentEmail());
    row.setAvatarMascot(bot.avatarPet().map(AssistantPetColor::id).orElse(null));
    PetLook look = bot.avatarLook().orElse(null);
    row.setAvatarHair(look == null || look.hair() == null ? null : look.hair().id());
    row.setAvatarHairColor(
        look == null || look.hairColor() == null ? null : look.hairColor().id());
    row.setAvatarGlasses(look == null || look.glasses() == null ? null : look.glasses().id());
    row.setBrandBackground(bot.brandColors().map(BrandColors::background).orElse(null));
    row.setBrandText(bot.brandColors().map(BrandColors::text).orElse(null));
    row.setBrandAccent(bot.brandColors().map(BrandColors::accent).orElse(null));
    row.setWhatsappPhoneNumberId(bot.whatsappPhoneNumberId().orElse(null));
    row.setWhatsappNumber(bot.whatsappNumber().orElse(null));
    row.setWhatsappRegisterPin(bot.whatsappRegisterPin().orElse(null));
    row.setWhatsappBusinessAccountId(bot.whatsappBusinessAccountId().orElse(null));
    row.setCoexistence(bot.isCoexistence());
    row.setPhoneContactsSync(bot.phoneContactsSync());
    row.setInboundRelayOnly(bot.inboundRelayOnly());
    row.setPhoneContactsSyncedAt(bot.phoneContactsSyncedAt().orElse(null));
    if (isNew || bot.edited(Bot.Editable.VOICEMAIL)) {
      VoicemailProvisioning voicemail = bot.voicemail();
      row.setVoicemailStatus(voicemail.status() == null ? null : voicemail.status().name());
      row.setVoicemailPhoneNumberId(voicemail.phoneNumberId());
      row.setVoicemailMediaId(voicemail.mediaId());
      row.setVoicemailScript(voicemail.script());
      row.setVoicemailRequestedAt(voicemail.requestedAt());
      row.setVoicemailConfiguredAt(voicemail.configuredAt());
      row.setVoicemailError(voicemail.error());
    }
    if (isNew || bot.edited(Bot.Editable.ADMIN_PHONE)) {
      row.setAdminPhone(bot.adminPhone().orElse(null));
      row.setAdminPhoneVerifiedAt(bot.adminPhoneVerifiedAt().orElse(null));
    }
    row.setInstagramUserId(bot.instagramUserId().orElse(null));
    row.setInstagramUsername(bot.instagramUsername().orElse(null));
    String igToken = bot.instagramAccessToken().orElse(null);
    row.setInstagramAccessToken(igToken == null || igToken.isBlank() ? null : cipher.encrypt(igToken));
    row.setInstagramTokenExpiresAt(bot.instagramTokenExpiresAt().orElse(null));
    row.setInstagramConnectedAt(bot.instagramConnectedAt().orElse(null));
    row.setStatus(bot.status());
    row.setReplyMode(bot.replyMode());
    row.setWhitelistNumbers(bot.whitelist().stream().map(E164Phone::value).toList());
    row.setDailyMessageLimit(bot.dailyMessageLimit().orElse(null));
    row.setNotificationEmail(bot.notificationEmail().map(Email::value).orElse(null));
    row.setEmailAllowlist(bot.emailAllowlist().stream().map(Email::value).toList());
    row.setDailyReminderEnabled(bot.dailyReminderEnabled());
    row.setDailyReminderTimezone(bot.dailyReminderTimezone().orElse(null));
    row.setDailyReminderInstruction(bot.dailyReminderInstruction().orElse(null));
    row.setDailyReminderTemplateName(bot.dailyReminderTemplateName().orElse(null));
    row.setDailyReminderTemplateLanguage(bot.dailyReminderTemplateLanguage().orElse(null));
    row.setDailyReminderTemplateParams(new ArrayList<>(bot.dailyReminderTemplateParams()));
    row.setDailyReminderFeedUrl(bot.dailyReminderFeedUrl().orElse(null));
    row.setDailyReminderWeeklyValues(
        toWeeklyRows(bot.dailyReminderWeeklyValues(), bot.dailyReminderWeeklyPriceMinor()));
    row.setDailyReminderDateOverrides(
        toOverrideRows(bot.dailyReminderDateOverrides(), bot.dailyReminderDatePriceOverrides()));
    row.setAppointmentRemindersEnabled(bot.appointmentRemindersEnabled());
    row.setAppointmentReminderLeadHours(bot.appointmentReminderLeadHoursConfigured().orElse(null));
    row.setAppointmentTemplateName(bot.appointmentTemplateName().orElse(null));
    row.setAppointmentTemplateLanguage(bot.appointmentTemplateLanguage().orElse(null));
    row.setAppointmentTemplateParams(new ArrayList<>(bot.appointmentTemplateParams()));
    row.setOrderCutoffEnabled(bot.orderCutoffEnabled());
    row.setOrderCutoffHour(bot.orderCutoffHour().orElse(null));
    row.setOrderCutoffMinute(bot.orderCutoffMinute().orElse(null));
    row.setOrderCutoffTimezone(bot.orderCutoffTimezone().orElse(null));
    row.setBatchPreorderEnabled(bot.batchPreorderEnabled());
    row.setBatchMinRations(bot.batchMinRations());
    row.setBatchPrepayEnabled(bot.batchPrepayEnabled());
    row.setBatchPrepayPriceMinor(bot.batchPrepayPriceMinor().orElse(null));
    row.setBatchPrepayDeliveryFeeMinor(bot.batchPrepayDeliveryFeeMinor().orElse(null));
    row.setBatchPickupAddress(bot.batchPickupAddress().orElse(null));
    row.setCheckoutPaymentMethods(new ArrayList<>(bot.checkoutPaymentMethods()));
    row.setOperatingHoursEnabled(bot.operatingHoursEnabled());
    row.setOperatingHoursTimezone(bot.operatingHoursTimezone().orElse(null));
    row.setOperatingHours(toRows(bot.operatingHours()));
    row.setVacationEnabled(bot.vacationEnabled());
    row.setVacationStart(bot.vacation().map(VacationWindow::start).orElse(null));
    row.setVacationEnd(bot.vacation().map(VacationWindow::end).orElse(null));
    row.setVacationTimezone(bot.vacation().map(w -> w.zone().getId()).orElse(null));
    row.setVacationNote(bot.vacation().map(VacationWindow::note).orElse(null));
    row.setOwnerAlertsEnabled(bot.ownerAlertsEnabled());
    row.setOwnerAlertsScope(bot.ownerAlertsScope().name());
    row.setReferralCampaign(bot.referralCampaign());
    row.setSurveys(new ArrayList<>(bot.surveys()));
    row.setVoiceCalls(bot.voiceCalls().orElse(null));
    row.setCapabilities(new ArrayList<>(bot.capabilities()));
    row.setCategory(bot.category().name());
    row.setCreatedAt(bot.createdAt());
    row.setUpdatedAt(bot.updatedAt());
  }

  Bot toDomain(BotJpaEntity row) {
    Bot bot = Bot.rehydrate(
        BotId.of(row.getId()),
        UserId.of(row.getUserId()),
        row.getName(),
        row.getPersonality(),
        row.getAvatarUrl(),
        row.getWhatsappPhoneNumberId(),
        row.getWhatsappNumber(),
        row.getWhatsappRegisterPin(),
        row.getWhatsappBusinessAccountId(),
        row.getStatus(),
        row.getReplyMode(),
        toE164(row.getWhitelistNumbers()),
        row.getDailyMessageLimit(),
        row.getLanguage(),
        row.getNotificationEmail() == null ? null : Email.of(row.getNotificationEmail()),
        toEmails(row.getEmailAllowlist()),
        row.isDailyReminderEnabled(),
        row.getDailyReminderTimezone(),
        row.getDailyReminderInstruction(),
        row.getDailyReminderTemplateName(),
        row.getDailyReminderTemplateLanguage(),
        row.getDailyReminderTemplateParams(),
        row.getDailyReminderFeedUrl(),
        row.isOrderCutoffEnabled(),
        row.getOrderCutoffHour(),
        row.getOrderCutoffMinute(),
        row.getOrderCutoffTimezone(),
        row.isBatchPreorderEnabled(),
        row.getBatchMinRations(),
        row.isOperatingHoursEnabled(),
        row.getOperatingHoursTimezone(),
        toSchedule(row.getOperatingHours()),
        row.getReferralCampaign(),
        row.getVoiceCalls(),
        row.getCapabilities(),
        row.getCreatedAt(),
        row.getUpdatedAt());
    // Set via the domain method (keeps rehydrate's signature stable); preserve updatedAt.
    bot.setCategory(BotCategory.fromString(row.getCategory()), row.getUpdatedAt());
    // A hand-edited or pre-V104 row with an empty zone keeps the domain default rather than
    // failing to load.
    if (row.getTimezone() != null && !row.getTimezone().isBlank()) {
      bot.setTimezone(row.getTimezone(), row.getUpdatedAt());
    }
    // Profile columns re-validate through the record: a hand-edited invalid row fails loudly
    // here rather than silently reaching a prompt.
    BusinessProfile profile = new BusinessProfile(
        row.getBusinessWebsite(), row.getBusinessDescription(), row.getBusinessStreet(),
        row.getBusinessCity(), row.getBusinessPostalCode(), row.getBusinessPhone(),
        row.getBusinessInstagram(), row.getBusinessMapsUrl());
    WebsiteKnowledgeStatus status = WebsiteKnowledgeStatus.fromString(row.getWebsiteKnowledgeStatus());
    WebsiteKnowledge knowledge = status == null
        ? WebsiteKnowledge.NONE
        : new WebsiteKnowledge(status, row.getWebsiteKnowledge(), row.getWebsiteFetchRequestedAt(),
            row.getWebsiteFetchedAt(), row.getWebsiteFetchError());
    bot.restoreBusinessProfile(profile, knowledge);
    VoicemailStatus voicemailStatus = VoicemailStatus.fromString(row.getVoicemailStatus());
    bot.restoreVoicemail(voicemailStatus == null
        ? VoicemailProvisioning.NONE
        : new VoicemailProvisioning(voicemailStatus, row.getVoicemailScript(),
            row.getVoicemailPhoneNumberId(), row.getVoicemailMediaId(),
            row.getVoicemailRequestedAt(), row.getVoicemailConfiguredAt(),
            row.getVoicemailError()));
    bot.setSurveys(row.getSurveys(), row.getUpdatedAt());
    bot.setCoexistence(row.isCoexistence(), row.getUpdatedAt());
    bot.setPhoneContactsSyncState(row.isPhoneContactsSync(), row.getPhoneContactsSyncedAt());
    bot.restoreInboundRelayOnly(row.isInboundRelayOnly());
    bot.restoreAvatarPet(lookOrNull(row));
    bot.restoreSupervisorEmails(row.isSupervisorBriefEmail(), row.isSupervisorUrgentEmail());
    bot.setAdminPhoneLink(row.getAdminPhone(), row.getAdminPhoneVerifiedAt());
    bot.setOwnerAlerts(row.isOwnerAlertsEnabled(),
        OwnerAlertScope.fromString(row.getOwnerAlertsScope()));
    // All-or-nothing by construction; tolerate a partial row (hand-edited DB) by ignoring it.
    if (row.getBrandBackground() != null && row.getBrandText() != null
        && row.getBrandAccent() != null) {
      bot.setBrandColors(
          BrandColors.of(row.getBrandBackground(), row.getBrandText(), row.getBrandAccent()),
          row.getUpdatedAt());
    }
    bot.setInstagramConnection(
        row.getInstagramUserId(),
        row.getInstagramUsername(),
        cipher.readStored(row.getInstagramAccessToken()),
        row.getInstagramTokenExpiresAt(),
        row.getInstagramConnectedAt());
    bot.setDailyReminderValues(
        toWeeklyValues(row.getDailyReminderWeeklyValues()),
        toOverrides(row.getDailyReminderDateOverrides()),
        row.getUpdatedAt());
    bot.setDailyReminderPrices(
        toWeeklyPrices(row.getDailyReminderWeeklyValues()),
        toOverridePrices(row.getDailyReminderDateOverrides()),
        row.getUpdatedAt());
    bot.setAppointmentReminders(
        row.isAppointmentRemindersEnabled(),
        row.getAppointmentReminderLeadHours(),
        row.getAppointmentTemplateName(),
        row.getAppointmentTemplateLanguage(),
        row.getAppointmentTemplateParams(),
        row.getUpdatedAt());
    // Same pattern for vacation mode. A stored enabled flag with no dates — or, since this
    // codebase hand-writes production SQL, with no timezone — would throw in
    // configureVacationMode, and throwing inside toDomain means the bot fails to LOAD AT ALL: a
    // total outage for that bot rather than one degraded feature. Skip it instead; the domain
    // accessor treats a missing window as no vacation.
    if (row.getVacationStart() != null
        && row.getVacationEnd() != null
        && row.getVacationTimezone() != null) {
      bot.configureVacationMode(
          row.isVacationEnabled(),
          row.getVacationStart(),
          row.getVacationEnd(),
          row.getVacationTimezone(),
          row.getVacationNote(),
          row.getUpdatedAt());
    }
    // Same pattern for the pay-first batch settings. A stored enabled flag with no price would
    // throw in configureBatchPrepay — skip it; the domain accessor treats it as disabled anyway.
    if (row.getBatchPrepayPriceMinor() != null) {
      bot.configureBatchPrepay(
          row.isBatchPrepayEnabled(), row.getBatchPrepayPriceMinor(),
          row.getBatchPrepayDeliveryFeeMinor(), row.getUpdatedAt());
    }
    if (row.getCheckoutPaymentMethods() != null && !row.getCheckoutPaymentMethods().isEmpty()) {
      bot.setCheckoutPaymentMethods(row.getCheckoutPaymentMethods(), row.getUpdatedAt());
    }
    if (row.getBatchPickupAddress() != null) {
      bot.setBatchPickupAddress(row.getBatchPickupAddress(), row.getUpdatedAt());
    }
    bot.markUnedited(); // the setters above only restored stored values
    return bot;
  }

  private static List<WeeklyValueRow> toWeeklyRows(
      Map<DayOfWeek, String> menu, Map<DayOfWeek, Long> prices) {
    List<WeeklyValueRow> out = new ArrayList<>();
    if (menu == null) return out;
    for (Map.Entry<DayOfWeek, String> e : menu.entrySet()) {
      Long price = prices == null ? null : prices.get(e.getKey());
      out.add(new WeeklyValueRow(e.getKey().name(), e.getValue(), price));
    }
    return out;
  }

  private static Map<DayOfWeek, String> toWeeklyValues(List<WeeklyValueRow> rows) {
    Map<DayOfWeek, String> out = new EnumMap<>(DayOfWeek.class);
    if (rows == null) return out;
    for (WeeklyValueRow r : rows) {
      if (r == null || r.getDay() == null || r.getValue() == null) continue;
      out.put(DayOfWeek.valueOf(r.getDay()), r.getValue());
    }
    return out;
  }

  private static Map<DayOfWeek, Long> toWeeklyPrices(List<WeeklyValueRow> rows) {
    Map<DayOfWeek, Long> out = new EnumMap<>(DayOfWeek.class);
    if (rows == null) return out;
    for (WeeklyValueRow r : rows) {
      if (r == null || r.getDay() == null || r.getPriceMinor() == null) continue;
      out.put(DayOfWeek.valueOf(r.getDay()), r.getPriceMinor());
    }
    return out;
  }

  private static List<DateOverrideRow> toOverrideRows(
      Map<LocalDate, String> overrides, Map<LocalDate, Long> prices) {
    List<DateOverrideRow> out = new ArrayList<>();
    if (overrides == null) return out;
    for (Map.Entry<LocalDate, String> e : overrides.entrySet()) {
      Long price = prices == null ? null : prices.get(e.getKey());
      out.add(new DateOverrideRow(e.getKey().toString(), e.getValue(), price));
    }
    return out;
  }

  private static Map<LocalDate, String> toOverrides(List<DateOverrideRow> rows) {
    Map<LocalDate, String> out = new java.util.LinkedHashMap<>();
    if (rows == null) return out;
    for (DateOverrideRow r : rows) {
      if (r == null || r.getDate() == null || r.getValue() == null) continue;
      out.put(LocalDate.parse(r.getDate()), r.getValue());
    }
    return out;
  }

  private static Map<LocalDate, Long> toOverridePrices(List<DateOverrideRow> rows) {
    Map<LocalDate, Long> out = new java.util.LinkedHashMap<>();
    if (rows == null) return out;
    for (DateOverrideRow r : rows) {
      if (r == null || r.getDate() == null || r.getPriceMinor() == null) continue;
      out.put(LocalDate.parse(r.getDate()), r.getPriceMinor());
    }
    return out;
  }

  private static List<OperatingHoursRow> toRows(Map<DayOfWeek, DayHours> schedule) {
    List<OperatingHoursRow> out = new ArrayList<>();
    if (schedule == null) return out;
    for (Map.Entry<DayOfWeek, DayHours> e : schedule.entrySet()) {
      out.add(new OperatingHoursRow(
          e.getKey().name(), e.getValue().open().toString(), e.getValue().close().toString()));
    }
    return out;
  }

  private static Map<DayOfWeek, DayHours> toSchedule(List<OperatingHoursRow> rows) {
    Map<DayOfWeek, DayHours> out = new EnumMap<>(DayOfWeek.class);
    if (rows == null) return out;
    for (OperatingHoursRow r : rows) {
      if (r == null || r.getDay() == null || r.getOpen() == null || r.getClose() == null) continue;
      out.put(
          DayOfWeek.valueOf(r.getDay()),
          new DayHours(LocalTime.parse(r.getOpen()), LocalTime.parse(r.getClose())));
    }
    return out;
  }

  private static List<E164Phone> toE164(List<String> values) {
    if (values == null) return List.of();
    List<E164Phone> out = new ArrayList<>(values.size());
    for (String v : values) out.add(E164Phone.of(v));
    return out;
  }

  private static List<Email> toEmails(List<String> values) {
    if (values == null) return List.of();
    List<Email> out = new ArrayList<>(values.size());
    for (String v : values) out.add(Email.of(v));
    return out;
  }

  @Override @Transactional
  public void clearAdminPhone(Bot expected) {
    jpa.clearAdminPhone(expected.id().value(), expected.ownerId().value(),
        expected.adminPhone().orElseThrow(), expected.adminPhoneVerifiedAt().orElseThrow());
  }
}
