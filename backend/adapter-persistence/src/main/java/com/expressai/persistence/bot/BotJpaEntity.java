package com.expressai.persistence.bot;

import com.expressai.domain.enums.BotStatus;
import com.expressai.domain.enums.ReplyMode;
import com.expressai.domain.valuetype.ReferralCampaignSettings;
import com.expressai.domain.valuetype.SurveySettings;
import com.expressai.domain.valuetype.VoiceCallSettings;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "bots")
public class BotJpaEntity {

  @Id
  @Column(name = "id", nullable = false, updatable = false)
  private String id;

  @Column(name = "user_id", nullable = false)
  private String userId;

  @Column(name = "name", nullable = false)
  private String name;

  @Column(name = "personality", nullable = false)
  private String personality;

  @Column(name = "avatar_url")
  private String avatarUrl;

  @Column(name = "supervisor_brief_email", nullable = false)
  private boolean supervisorBriefEmail = true;

  @Column(name = "supervisor_urgent_email", nullable = false)
  private boolean supervisorUrgentEmail = true;

  @Column(name = "avatar_mascot", length = 16)
  private String avatarMascot;

  @Column(name = "avatar_hair", length = 16)
  private String avatarHair;

  @Column(name = "avatar_hair_color", length = 16)
  private String avatarHairColor;

  @Column(name = "avatar_glasses", length = 16)
  private String avatarGlasses;

  @Column(name = "brand_background")
  private String brandBackground;

  @Column(name = "brand_text")
  private String brandText;

  @Column(name = "brand_accent")
  private String brandAccent;

  @Column(name = "whatsapp_phone_number_id", length = 191)
  private String whatsappPhoneNumberId;

  @Column(name = "whatsapp_number")
  private String whatsappNumber;

  @Column(name = "whatsapp_register_pin", length = 6)
  private String whatsappRegisterPin;

  @Column(name = "whatsapp_business_account_id", length = 191)
  private String whatsappBusinessAccountId;

  @Column(name = "coexistence", nullable = false)
  private boolean coexistence;

  @Column(name = "phone_contacts_sync", nullable = false)
  private boolean phoneContactsSync;

  @Column(name = "inbound_relay_only", nullable = false)
  private boolean inboundRelayOnly;

  @Column(name = "phone_contacts_synced_at")
  private Instant phoneContactsSyncedAt;

  @Column(name = "admin_phone", length = 20)
  private String adminPhone;

  @Column(name = "admin_phone_verified_at")
  private Instant adminPhoneVerifiedAt;

  @Column(name = "instagram_user_id", length = 64)
  private String instagramUserId;

  @Column(name = "instagram_username", length = 191)
  private String instagramUsername;

  @Column(name = "instagram_access_token", columnDefinition = "text")
  private String instagramAccessToken;

  @Column(name = "instagram_token_expires_at")
  private Instant instagramTokenExpiresAt;

  @Column(name = "instagram_connected_at")
  private Instant instagramConnectedAt;

  @Enumerated(EnumType.STRING)
  @Column(name = "status", nullable = false)
  private BotStatus status;

  @Enumerated(EnumType.STRING)
  @Column(name = "reply_mode", nullable = false)
  private ReplyMode replyMode;

  @JdbcTypeCode(SqlTypes.JSON)
  @Column(name = "whitelist_numbers", nullable = false, columnDefinition = "jsonb")
  private List<String> whitelistNumbers = new ArrayList<>();

  @Column(name = "daily_message_limit")
  private Integer dailyMessageLimit;

  @Column(name = "language", nullable = false, length = 5)
  private String language;

  @Column(name = "timezone", nullable = false, length = 64)
  private String timezone;

  @Column(name = "business_website")
  private String businessWebsite;
  @Column(name = "business_description", length = 500)
  private String businessDescription;
  @Column(name = "business_street", length = 200)
  private String businessStreet;
  @Column(name = "business_city", length = 120)
  private String businessCity;
  @Column(name = "business_postal_code", length = 20)
  private String businessPostalCode;
  @Column(name = "business_phone", length = 20)
  private String businessPhone;
  @Column(name = "business_instagram", length = 30)
  private String businessInstagram;
  @Column(name = "business_maps_url")
  private String businessMapsUrl;
  @Column(name = "website_knowledge_status", length = 16)
  private String websiteKnowledgeStatus;
  @Column(name = "website_knowledge")
  private String websiteKnowledge;
  @Column(name = "website_fetch_requested_at")
  private Instant websiteFetchRequestedAt;
  @Column(name = "website_fetched_at")
  private Instant websiteFetchedAt;
  @Column(name = "website_fetch_error", length = 500)
  private String websiteFetchError;
  // Meta calling.voicemail provisioning (V111).
  @Column(name = "voicemail_status", length = 16)
  private String voicemailStatus;
  @Column(name = "voicemail_phone_number_id", length = 64)
  private String voicemailPhoneNumberId;
  @Column(name = "voicemail_media_id", length = 64)
  private String voicemailMediaId;
  @Column(name = "voicemail_script", length = 600)
  private String voicemailScript;
  @Column(name = "voicemail_requested_at")
  private Instant voicemailRequestedAt;
  @Column(name = "voicemail_configured_at")
  private Instant voicemailConfiguredAt;
  @Column(name = "voicemail_error", length = 500)
  private String voicemailError;

  @Column(name = "category", nullable = false, length = 32)
  private String category = "GENERAL";

  @Column(name = "notification_email", length = 191)
  private String notificationEmail;

  @JdbcTypeCode(SqlTypes.JSON)
  @Column(name = "email_allowlist", nullable = false, columnDefinition = "jsonb")
  private List<String> emailAllowlist = new ArrayList<>();

  @Column(name = "daily_reminder_enabled", nullable = false)
  private boolean dailyReminderEnabled;

  @Column(name = "daily_reminder_timezone", length = 64)
  private String dailyReminderTimezone;

  @Column(name = "daily_reminder_instruction", columnDefinition = "text")
  private String dailyReminderInstruction;

  @Column(name = "daily_reminder_template_name", length = 512)
  private String dailyReminderTemplateName;

  @Column(name = "daily_reminder_template_language", length = 16)
  private String dailyReminderTemplateLanguage;

  @JdbcTypeCode(SqlTypes.JSON)
  @Column(name = "daily_reminder_template_params", nullable = false, columnDefinition = "jsonb")
  private List<String> dailyReminderTemplateParams = new ArrayList<>();

  @Column(name = "daily_reminder_feed_url", length = 2048)
  private String dailyReminderFeedUrl;

  @JdbcTypeCode(SqlTypes.JSON)
  @Column(name = "daily_reminder_weekly_values", nullable = false, columnDefinition = "jsonb")
  private List<WeeklyValueRow> dailyReminderWeeklyValues = new ArrayList<>();

  @JdbcTypeCode(SqlTypes.JSON)
  @Column(name = "daily_reminder_date_overrides", nullable = false, columnDefinition = "jsonb")
  private List<DateOverrideRow> dailyReminderDateOverrides = new ArrayList<>();

  @Column(name = "appointment_reminders_enabled", nullable = false)
  private boolean appointmentRemindersEnabled;

  @Column(name = "appointment_reminder_lead_hours")
  private Integer appointmentReminderLeadHours;

  @Column(name = "appointment_template_name", length = 512)
  private String appointmentTemplateName;

  @Column(name = "appointment_template_language", length = 16)
  private String appointmentTemplateLanguage;

  @JdbcTypeCode(SqlTypes.JSON)
  @Column(name = "appointment_template_params", nullable = false, columnDefinition = "jsonb")
  private List<String> appointmentTemplateParams = new ArrayList<>();

  @Column(name = "order_cutoff_enabled", nullable = false)
  private boolean orderCutoffEnabled;

  @Column(name = "order_cutoff_hour")
  private Integer orderCutoffHour;

  @Column(name = "order_cutoff_minute")
  private Integer orderCutoffMinute;

  @Column(name = "order_cutoff_timezone", length = 64)
  private String orderCutoffTimezone;

  @Column(name = "batch_preorder_enabled", nullable = false)
  private boolean batchPreorderEnabled;

  @Column(name = "batch_min_rations", nullable = false)
  private int batchMinRations = 10;

  @Column(name = "batch_prepay_enabled", nullable = false)
  private boolean batchPrepayEnabled;

  @Column(name = "batch_prepay_price_minor")
  private Long batchPrepayPriceMinor;

  @Column(name = "batch_prepay_delivery_fee_minor")
  private Long batchPrepayDeliveryFeeMinor;

  @Column(name = "batch_pickup_address")
  private String batchPickupAddress;

  @JdbcTypeCode(SqlTypes.JSON)
  @Column(name = "checkout_payment_methods", nullable = false, columnDefinition = "jsonb")
  private List<String> checkoutPaymentMethods = new ArrayList<>();

  @Column(name = "operating_hours_enabled", nullable = false)
  private boolean operatingHoursEnabled;

  @Column(name = "operating_hours_timezone", length = 64)
  private String operatingHoursTimezone;

  @JdbcTypeCode(SqlTypes.JSON)
  @Column(name = "operating_hours", nullable = false, columnDefinition = "jsonb")
  private List<OperatingHoursRow> operatingHours = new ArrayList<>();

  @Column(name = "vacation_enabled", nullable = false)
  private boolean vacationEnabled;

  @Column(name = "vacation_start")
  private LocalDate vacationStart;

  @Column(name = "vacation_end")
  private LocalDate vacationEnd;

  @Column(name = "vacation_timezone", length = 64)
  private String vacationTimezone;

  @Column(name = "vacation_note", columnDefinition = "text")
  private String vacationNote;

  @Column(name = "owner_alerts_enabled", nullable = false)
  private boolean ownerAlertsEnabled = true;

  @Column(name = "owner_alerts_scope", nullable = false, length = 16)
  private String ownerAlertsScope = "ALL";

  @JdbcTypeCode(SqlTypes.JSON)
  @Column(name = "referral_campaign", columnDefinition = "jsonb")
  private ReferralCampaignSettings referralCampaign;

  @JdbcTypeCode(SqlTypes.JSON)
  @Column(name = "surveys", nullable = false, columnDefinition = "jsonb")
  private List<SurveySettings> surveys = new ArrayList<>();

  @JdbcTypeCode(SqlTypes.JSON)
  @Column(name = "voice_calls", columnDefinition = "jsonb")
  private VoiceCallSettings voiceCalls;

  @JdbcTypeCode(SqlTypes.JSON)
  @Column(name = "capabilities", nullable = false, columnDefinition = "jsonb")
  private List<String> capabilities = new ArrayList<>();

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;

  @Column(name = "updated_at", nullable = false)
  private Instant updatedAt;

  protected BotJpaEntity() {}

  public BotJpaEntity(String id, String userId) {
    this.id = id;
    this.userId = userId;
  }

  public String getId() { return id; }
  public String getUserId() { return userId; }
  public String getName() { return name; }
  public String getPersonality() { return personality; }
  public String getAvatarUrl() { return avatarUrl; }
  public String getBrandBackground() { return brandBackground; }
  public String getBrandText() { return brandText; }
  public String getBrandAccent() { return brandAccent; }
  public String getAvatarMascot() { return avatarMascot; }
  public String getAvatarHair() { return avatarHair; }
  public String getAvatarHairColor() { return avatarHairColor; }
  public String getAvatarGlasses() { return avatarGlasses; }
  public boolean isSupervisorBriefEmail() { return supervisorBriefEmail; }
  public boolean isSupervisorUrgentEmail() { return supervisorUrgentEmail; }
  public void setSupervisorBriefEmail(boolean v) { this.supervisorBriefEmail = v; }
  public void setSupervisorUrgentEmail(boolean v) { this.supervisorUrgentEmail = v; }
  public String getWhatsappPhoneNumberId() { return whatsappPhoneNumberId; }
  public String getWhatsappNumber() { return whatsappNumber; }
  public String getWhatsappRegisterPin() { return whatsappRegisterPin; }
  public String getWhatsappBusinessAccountId() { return whatsappBusinessAccountId; }
  public boolean isCoexistence() { return coexistence; }
  public boolean isPhoneContactsSync() { return phoneContactsSync; }
  public boolean isInboundRelayOnly() { return inboundRelayOnly; }
  public Instant getPhoneContactsSyncedAt() { return phoneContactsSyncedAt; }
  public String getAdminPhone() { return adminPhone; }
  public Instant getAdminPhoneVerifiedAt() { return adminPhoneVerifiedAt; }
  public String getInstagramUserId() { return instagramUserId; }
  public String getInstagramUsername() { return instagramUsername; }
  public String getInstagramAccessToken() { return instagramAccessToken; }
  public Instant getInstagramTokenExpiresAt() { return instagramTokenExpiresAt; }
  public Instant getInstagramConnectedAt() { return instagramConnectedAt; }
  public BotStatus getStatus() { return status; }
  public ReplyMode getReplyMode() { return replyMode; }
  public List<String> getWhitelistNumbers() { return whitelistNumbers; }
  public Integer getDailyMessageLimit() { return dailyMessageLimit; }
  public String getLanguage() { return language; }
  public String getTimezone() { return timezone; }
  public String getBusinessWebsite() { return businessWebsite; }
  public String getBusinessDescription() { return businessDescription; }
  public String getBusinessStreet() { return businessStreet; }
  public String getBusinessCity() { return businessCity; }
  public String getBusinessPostalCode() { return businessPostalCode; }
  public String getBusinessPhone() { return businessPhone; }
  public String getBusinessInstagram() { return businessInstagram; }
  public String getBusinessMapsUrl() { return businessMapsUrl; }
  public String getWebsiteKnowledgeStatus() { return websiteKnowledgeStatus; }
  public String getWebsiteKnowledge() { return websiteKnowledge; }
  public Instant getWebsiteFetchRequestedAt() { return websiteFetchRequestedAt; }
  public Instant getWebsiteFetchedAt() { return websiteFetchedAt; }
  public String getWebsiteFetchError() { return websiteFetchError; }
  public String getVoicemailStatus() { return voicemailStatus; }
  public String getVoicemailPhoneNumberId() { return voicemailPhoneNumberId; }
  public String getVoicemailMediaId() { return voicemailMediaId; }
  public String getVoicemailScript() { return voicemailScript; }
  public Instant getVoicemailRequestedAt() { return voicemailRequestedAt; }
  public Instant getVoicemailConfiguredAt() { return voicemailConfiguredAt; }
  public String getVoicemailError() { return voicemailError; }
  public String getCategory() { return category; }
  public String getNotificationEmail() { return notificationEmail; }
  public List<String> getEmailAllowlist() { return emailAllowlist; }
  public boolean isDailyReminderEnabled() { return dailyReminderEnabled; }
  public String getDailyReminderTimezone() { return dailyReminderTimezone; }
  public String getDailyReminderInstruction() { return dailyReminderInstruction; }
  public String getDailyReminderTemplateName() { return dailyReminderTemplateName; }
  public String getDailyReminderTemplateLanguage() { return dailyReminderTemplateLanguage; }
  public List<String> getDailyReminderTemplateParams() { return dailyReminderTemplateParams; }
  public String getDailyReminderFeedUrl() { return dailyReminderFeedUrl; }
  public List<WeeklyValueRow> getDailyReminderWeeklyValues() { return dailyReminderWeeklyValues; }
  public List<DateOverrideRow> getDailyReminderDateOverrides() { return dailyReminderDateOverrides; }
  public boolean isAppointmentRemindersEnabled() { return appointmentRemindersEnabled; }
  public Integer getAppointmentReminderLeadHours() { return appointmentReminderLeadHours; }
  public String getAppointmentTemplateName() { return appointmentTemplateName; }
  public String getAppointmentTemplateLanguage() { return appointmentTemplateLanguage; }
  public List<String> getAppointmentTemplateParams() { return appointmentTemplateParams; }
  public boolean isOrderCutoffEnabled() { return orderCutoffEnabled; }
  public Integer getOrderCutoffHour() { return orderCutoffHour; }
  public Integer getOrderCutoffMinute() { return orderCutoffMinute; }
  public String getOrderCutoffTimezone() { return orderCutoffTimezone; }
  public boolean isBatchPreorderEnabled() { return batchPreorderEnabled; }
  public int getBatchMinRations() { return batchMinRations; }
  public boolean isBatchPrepayEnabled() { return batchPrepayEnabled; }
  public Long getBatchPrepayPriceMinor() { return batchPrepayPriceMinor; }
  public Long getBatchPrepayDeliveryFeeMinor() { return batchPrepayDeliveryFeeMinor; }
  public String getBatchPickupAddress() { return batchPickupAddress; }
  public List<String> getCheckoutPaymentMethods() { return checkoutPaymentMethods; }
  public boolean isOperatingHoursEnabled() { return operatingHoursEnabled; }
  public String getOperatingHoursTimezone() { return operatingHoursTimezone; }
  public List<OperatingHoursRow> getOperatingHours() { return operatingHours; }
  public boolean isVacationEnabled() { return vacationEnabled; }
  public LocalDate getVacationStart() { return vacationStart; }
  public LocalDate getVacationEnd() { return vacationEnd; }
  public String getVacationTimezone() { return vacationTimezone; }
  public String getVacationNote() { return vacationNote; }
  public boolean isOwnerAlertsEnabled() { return ownerAlertsEnabled; }
  public String getOwnerAlertsScope() { return ownerAlertsScope; }
  public ReferralCampaignSettings getReferralCampaign() { return referralCampaign; }
  public List<SurveySettings> getSurveys() { return surveys; }
  public VoiceCallSettings getVoiceCalls() { return voiceCalls; }
  public List<String> getCapabilities() { return capabilities; }
  public Instant getCreatedAt() { return createdAt; }
  public Instant getUpdatedAt() { return updatedAt; }

  public void setName(String name) { this.name = name; }
  public void setPersonality(String personality) { this.personality = personality; }
  public void setAvatarUrl(String avatarUrl) { this.avatarUrl = avatarUrl; }
  public void setBrandBackground(String v) { this.brandBackground = v; }
  public void setBrandText(String v) { this.brandText = v; }
  public void setBrandAccent(String v) { this.brandAccent = v; }
  public void setAvatarMascot(String v) { this.avatarMascot = v; }
  public void setAvatarHair(String v) { this.avatarHair = v; }
  public void setAvatarHairColor(String v) { this.avatarHairColor = v; }
  public void setAvatarGlasses(String v) { this.avatarGlasses = v; }
  public void setWhatsappPhoneNumberId(String v) { this.whatsappPhoneNumberId = v; }
  public void setWhatsappNumber(String v) { this.whatsappNumber = v; }
  public void setWhatsappRegisterPin(String v) { this.whatsappRegisterPin = v; }
  public void setWhatsappBusinessAccountId(String v) { this.whatsappBusinessAccountId = v; }
  public void setCoexistence(boolean v) { this.coexistence = v; }
  public void setPhoneContactsSync(boolean v) { this.phoneContactsSync = v; }
  public void setInboundRelayOnly(boolean v) { this.inboundRelayOnly = v; }
  public void setPhoneContactsSyncedAt(Instant v) { this.phoneContactsSyncedAt = v; }
  public void setAdminPhone(String v) { this.adminPhone = v; }
  public void setAdminPhoneVerifiedAt(Instant v) { this.adminPhoneVerifiedAt = v; }
  public void setInstagramUserId(String v) { this.instagramUserId = v; }
  public void setInstagramUsername(String v) { this.instagramUsername = v; }
  public void setInstagramAccessToken(String v) { this.instagramAccessToken = v; }
  public void setInstagramTokenExpiresAt(Instant v) { this.instagramTokenExpiresAt = v; }
  public void setInstagramConnectedAt(Instant v) { this.instagramConnectedAt = v; }
  public void setStatus(BotStatus status) { this.status = status; }
  public void setReplyMode(ReplyMode replyMode) { this.replyMode = replyMode; }
  public void setWhitelistNumbers(List<String> v) { this.whitelistNumbers = v; }
  public void setDailyMessageLimit(Integer v) { this.dailyMessageLimit = v; }
  public void setLanguage(String v) { this.language = v; }
  public void setTimezone(String v) { this.timezone = v; }
  public void setBusinessWebsite(String v) { this.businessWebsite = v; }
  public void setBusinessDescription(String v) { this.businessDescription = v; }
  public void setBusinessStreet(String v) { this.businessStreet = v; }
  public void setBusinessCity(String v) { this.businessCity = v; }
  public void setBusinessPostalCode(String v) { this.businessPostalCode = v; }
  public void setBusinessPhone(String v) { this.businessPhone = v; }
  public void setBusinessInstagram(String v) { this.businessInstagram = v; }
  public void setBusinessMapsUrl(String v) { this.businessMapsUrl = v; }
  public void setWebsiteKnowledgeStatus(String v) { this.websiteKnowledgeStatus = v; }
  public void setWebsiteKnowledge(String v) { this.websiteKnowledge = v; }
  public void setWebsiteFetchRequestedAt(Instant v) { this.websiteFetchRequestedAt = v; }
  public void setWebsiteFetchedAt(Instant v) { this.websiteFetchedAt = v; }
  public void setWebsiteFetchError(String v) { this.websiteFetchError = v; }
  public void setVoicemailStatus(String v) { this.voicemailStatus = v; }
  public void setVoicemailPhoneNumberId(String v) { this.voicemailPhoneNumberId = v; }
  public void setVoicemailMediaId(String v) { this.voicemailMediaId = v; }
  public void setVoicemailScript(String v) { this.voicemailScript = v; }
  public void setVoicemailRequestedAt(Instant v) { this.voicemailRequestedAt = v; }
  public void setVoicemailConfiguredAt(Instant v) { this.voicemailConfiguredAt = v; }
  public void setVoicemailError(String v) { this.voicemailError = v; }
  public void setCategory(String v) { this.category = v; }
  public void setNotificationEmail(String v) { this.notificationEmail = v; }
  public void setEmailAllowlist(List<String> v) { this.emailAllowlist = v; }
  public void setDailyReminderEnabled(boolean v) { this.dailyReminderEnabled = v; }
  public void setDailyReminderTimezone(String v) { this.dailyReminderTimezone = v; }
  public void setDailyReminderInstruction(String v) { this.dailyReminderInstruction = v; }
  public void setDailyReminderTemplateName(String v) { this.dailyReminderTemplateName = v; }
  public void setDailyReminderTemplateLanguage(String v) { this.dailyReminderTemplateLanguage = v; }
  public void setDailyReminderTemplateParams(List<String> v) { this.dailyReminderTemplateParams = v; }
  public void setDailyReminderFeedUrl(String v) { this.dailyReminderFeedUrl = v; }
  public void setDailyReminderWeeklyValues(List<WeeklyValueRow> v) { this.dailyReminderWeeklyValues = v; }
  public void setDailyReminderDateOverrides(List<DateOverrideRow> v) { this.dailyReminderDateOverrides = v; }
  public void setAppointmentRemindersEnabled(boolean v) { this.appointmentRemindersEnabled = v; }
  public void setAppointmentReminderLeadHours(Integer v) { this.appointmentReminderLeadHours = v; }
  public void setAppointmentTemplateName(String v) { this.appointmentTemplateName = v; }
  public void setAppointmentTemplateLanguage(String v) { this.appointmentTemplateLanguage = v; }
  public void setAppointmentTemplateParams(List<String> v) { this.appointmentTemplateParams = v; }
  public void setOrderCutoffEnabled(boolean v) { this.orderCutoffEnabled = v; }
  public void setOrderCutoffHour(Integer v) { this.orderCutoffHour = v; }
  public void setOrderCutoffMinute(Integer v) { this.orderCutoffMinute = v; }
  public void setOrderCutoffTimezone(String v) { this.orderCutoffTimezone = v; }
  public void setBatchPreorderEnabled(boolean v) { this.batchPreorderEnabled = v; }
  public void setBatchMinRations(int v) { this.batchMinRations = v; }
  public void setBatchPrepayEnabled(boolean v) { this.batchPrepayEnabled = v; }
  public void setBatchPrepayPriceMinor(Long v) { this.batchPrepayPriceMinor = v; }
  public void setBatchPrepayDeliveryFeeMinor(Long v) { this.batchPrepayDeliveryFeeMinor = v; }
  public void setBatchPickupAddress(String v) { this.batchPickupAddress = v; }
  public void setCheckoutPaymentMethods(List<String> v) { this.checkoutPaymentMethods = v; }
  public void setOperatingHoursEnabled(boolean v) { this.operatingHoursEnabled = v; }
  public void setOperatingHoursTimezone(String v) { this.operatingHoursTimezone = v; }
  public void setOperatingHours(List<OperatingHoursRow> v) { this.operatingHours = v; }
  public void setVacationEnabled(boolean v) { this.vacationEnabled = v; }
  public void setVacationStart(LocalDate v) { this.vacationStart = v; }
  public void setVacationEnd(LocalDate v) { this.vacationEnd = v; }
  public void setVacationTimezone(String v) { this.vacationTimezone = v; }
  public void setVacationNote(String v) { this.vacationNote = v; }
  public void setOwnerAlertsEnabled(boolean v) { this.ownerAlertsEnabled = v; }
  public void setOwnerAlertsScope(String v) { this.ownerAlertsScope = v; }
  public void setReferralCampaign(ReferralCampaignSettings v) { this.referralCampaign = v; }
  public void setSurveys(List<SurveySettings> v) { this.surveys = v == null ? new ArrayList<>() : v; }
  public void setVoiceCalls(VoiceCallSettings v) { this.voiceCalls = v; }
  public void setCapabilities(List<String> v) { this.capabilities = v; }
  public void setCreatedAt(Instant v) { this.createdAt = v; }
  public void setUpdatedAt(Instant v) { this.updatedAt = v; }
}
