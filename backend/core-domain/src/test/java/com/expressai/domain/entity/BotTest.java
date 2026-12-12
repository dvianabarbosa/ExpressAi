package com.expressai.domain.entity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.expressai.domain.enums.BotCategory;
import com.expressai.domain.enums.BotStatus;
import com.expressai.domain.enums.ReplyMode;
import com.expressai.domain.enums.WebsiteKnowledgeStatus;
import com.expressai.domain.exception.BotOwnershipException;
import com.expressai.domain.exception.CapabilityNotProvisionedException;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.BusinessProfile;
import com.expressai.domain.valuetype.DayHours;
import com.expressai.domain.valuetype.E164Phone;
import com.expressai.domain.valuetype.Email;
import com.expressai.domain.valuetype.ReferralCampaignSettings;
import com.expressai.domain.valuetype.WebsiteKnowledge;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

class BotTest {

  private static final BotId BOT_ID = BotId.of("b_1");
  private static final UserId OWNER = UserId.of("u_1");
  private static final UserId STRANGER = UserId.of("u_2");
  private static final Instant NOW = Instant.parse("2026-04-25T10:00:00Z");

  private Bot newBot() {
    return Bot.create(BOT_ID, OWNER, "Helper", "Be friendly and concise.", NOW);
  }

  @Nested
  class Creation {

    @Test
    void newBotHasSensibleDefaults() {
      Bot bot = newBot();

      assertThat(bot.id()).isEqualTo(BOT_ID);
      assertThat(bot.ownerId()).isEqualTo(OWNER);
      assertThat(bot.name()).isEqualTo("Helper");
      assertThat(bot.personality()).isEqualTo("Be friendly and concise.");
      assertThat(bot.status()).isEqualTo(BotStatus.CREATED);
      assertThat(bot.replyMode()).isEqualTo(ReplyMode.WHITELIST);
      assertThat(bot.language()).isEqualTo("es");
      assertThat(bot.whitelist()).isEmpty();
      assertThat(bot.emailAllowlist()).isEmpty();
      assertThat(bot.dailyMessageLimit()).isEmpty();
      assertThat(bot.notificationEmail()).isEmpty();
      assertThat(bot.whatsappPhoneNumberId()).isEmpty();
    }

    @Test
    void newBotStartsWithInstagramVoiceCallsAndIntegrationsCapabilities() {
      // Instagram is a base channel like WhatsApp: every bot is born able to connect it,
      // independently of whether a WhatsApp number ever gets attached. Voice calls are
      // self-serve since 2026-10-15: the owner's switch, not a platform grant, turns them on.
      // Integrations (webhooks + API keys) since 2026-10-22: bots created after V73 lacked it.
      Bot bot = newBot();

      assertThat(bot.capabilities())
          .containsExactly(
              Bot.CAPABILITY_INSTAGRAM, Bot.CAPABILITY_VOICE_CALLS, Bot.CAPABILITY_INTEGRATIONS);
    }

    @Test
    void rejectsBlankName() {
      assertThatThrownBy(() -> Bot.create(BOT_ID, OWNER, " ", "p", NOW))
          .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void rejectsBlankPersonality() {
      assertThatThrownBy(() -> Bot.create(BOT_ID, OWNER, "n", "  ", NOW))
          .isInstanceOf(IllegalArgumentException.class);
    }
  }

  @Nested
  class Ownership {

    @Test
    void allowsOwner() {
      assertThatCode(() -> newBot().assertOwnedBy(OWNER)).doesNotThrowAnyException();
    }

    @Test
    void rejectsStranger() {
      assertThatThrownBy(() -> newBot().assertOwnedBy(STRANGER))
          .isInstanceOf(BotOwnershipException.class);
    }
  }

  @Nested
  class WhatsappBinding {

    @Test
    void attachingPhoneNumberMakesBotConnectedImmediately() {
      Bot bot = newBot();
      bot.attachWhatsappPhoneNumber(
          "PHONE_NUMBER_ID_123", "+15551234567", NOW.plusSeconds(10));

      assertThat(bot.whatsappPhoneNumberId()).contains("PHONE_NUMBER_ID_123");
      assertThat(bot.whatsappNumber()).contains("+15551234567");
      assertThat(bot.status()).isEqualTo(BotStatus.CONNECTED);
      assertThat(bot.updatedAt()).isEqualTo(NOW.plusSeconds(10));
    }

    @Test
    void attachingPhoneNumberWithoutDisplayLeavesWhatsappNumberEmpty() {
      Bot bot = newBot();
      bot.attachWhatsappPhoneNumber("PHONE_NUMBER_ID_123", null, NOW);

      assertThat(bot.whatsappPhoneNumberId()).contains("PHONE_NUMBER_ID_123");
      assertThat(bot.whatsappNumber()).isEmpty();
      assertThat(bot.status()).isEqualTo(BotStatus.CONNECTED);
    }

    @Test
    void rejectsBlankPhoneNumberId() {
      Bot bot = newBot();
      assertThatThrownBy(() -> bot.attachWhatsappPhoneNumber(" ", "+15551234567", NOW))
          .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void disconnectingClearsBindingAndMovesToDisconnected() {
      Bot bot = newBot();
      bot.setWhatsappBusinessAccountId("WABA_1", NOW);
      bot.attachWhatsappPhoneNumber("PHONE_NUMBER_ID_123", "+15551234567", NOW);
      bot.setCoexistence(true, NOW);

      boolean changed = bot.disconnectWhatsapp(NOW.plusSeconds(20));

      assertThat(changed).isTrue();
      assertThat(bot.status()).isEqualTo(BotStatus.DISCONNECTED);
      assertThat(bot.whatsappPhoneNumberId()).isEmpty();
      assertThat(bot.whatsappNumber()).isEmpty();
      assertThat(bot.whatsappBusinessAccountId()).isEmpty();
      assertThat(bot.isCoexistence()).isFalse();
      assertThat(bot.updatedAt()).isEqualTo(NOW.plusSeconds(20));
    }

    @Test
    void disconnectingANeverConnectedBotIsANoOp() {
      Bot bot = newBot();

      boolean changed = bot.disconnectWhatsapp(NOW.plusSeconds(20));

      assertThat(changed).isFalse();
      assertThat(bot.status()).isEqualTo(BotStatus.CREATED);
    }
  }

  @Nested
  class Settings {

    @Test
    void replyModeChangeIsApplied() {
      Bot bot = newBot();
      bot.changeReplyMode(ReplyMode.WHITELIST, NOW.plusSeconds(1));

      assertThat(bot.replyMode()).isEqualTo(ReplyMode.WHITELIST);
    }

    @Test
    void whitelistReplacesExistingNumbers() {
      Bot bot = newBot();
      bot.replaceWhitelist(
          List.of(E164Phone.of("+5511999999999"), E164Phone.of("+12025550123")),
          NOW.plusSeconds(1));

      assertThat(bot.whitelist()).extracting(E164Phone::value)
          .containsExactly("+5511999999999", "+12025550123");
    }

    @Test
    void knowledgeHostnamesAreEmptyWithoutABusinessWebsite() {
      Bot bot = newBot();
      assertThat(bot.knowledgeHostnames()).isEmpty();
    }

    @Test
    void emailAllowlistDeduplicatesByCanonicalEmail() {
      Bot bot = newBot();
      bot.replaceEmailAllowlist(
          List.of(Email.of("a@b.com"), Email.of("A@B.COM"), Email.of("c@d.com")),
          NOW.plusSeconds(1));

      assertThat(bot.emailAllowlist()).extracting(Email::value)
          .containsExactlyInAnyOrder("a@b.com", "c@d.com");
    }

    @Test
    void dailyMessageLimitMustBePositive() {
      Bot bot = newBot();

      assertThatThrownBy(() -> bot.setDailyMessageLimit(0, NOW))
          .isInstanceOf(IllegalArgumentException.class);
      assertThatThrownBy(() -> bot.setDailyMessageLimit(-5, NOW))
          .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void canClearDailyMessageLimit() {
      Bot bot = newBot();
      bot.setDailyMessageLimit(50, NOW);
      bot.clearDailyMessageLimit(NOW.plusSeconds(1));

      assertThat(bot.dailyMessageLimit()).isEmpty();
    }

    @Test
    void languageRestrictedToSupportedLocales() {
      Bot bot = newBot();
      bot.setLanguage("en", NOW);
      assertThat(bot.language()).isEqualTo("en");

      assertThatThrownBy(() -> bot.setLanguage("fr", NOW))
          .isInstanceOf(IllegalArgumentException.class);
    }

    /** V104: every bot has a business timezone from birth, so no zone chain ever ends in UTC. */
    @Test
    void everyBotIsBornInTheDefaultTimezone() {
      Bot bot = newBot();
      assertThat(bot.timezone()).isEqualTo("Europe/Madrid");
      assertThat(bot.zone()).isEqualTo(java.time.ZoneId.of("Europe/Madrid"));
    }

    @Test
    void timezoneMustBeAKnownIanaId() {
      Bot bot = newBot();
      bot.setTimezone("America/Sao_Paulo", NOW);
      assertThat(bot.timezone()).isEqualTo("America/Sao_Paulo");

      assertThatThrownBy(() -> bot.setTimezone("Mars/Olympus", NOW))
          .isInstanceOf(IllegalArgumentException.class);
      assertThatThrownBy(() -> bot.setTimezone(" ", NOW))
          .isInstanceOf(IllegalArgumentException.class);
      assertThat(bot.timezone()).isEqualTo("America/Sao_Paulo");
    }

    @Test
    void everyBotIsCategorisedDefaultingToGeneral() {
      assertThat(newBot().category()).isEqualTo(BotCategory.GENERAL);
    }

    @Test
    void categoryCanBeAssigned() {
      Bot bot = newBot();
      bot.setCategory(BotCategory.HR, NOW);
      assertThat(bot.category()).isEqualTo(BotCategory.HR);
    }
  }

  @Nested
  class ReplyEligibility {

    @Test
    void allModeAcceptsAllSenders() {
      Bot bot = newBot();
      bot.changeReplyMode(ReplyMode.ALL, NOW);
      assertThat(bot.shouldReplyTo(false, E164Phone.of("+5511999999999"))).isTrue();
      assertThat(bot.shouldReplyTo(true,  E164Phone.of("+5511999999999"))).isTrue();
    }

    @Test
    void selfOnlyAcceptsOnlyFromMe() {
      Bot bot = newBot();
      bot.changeReplyMode(ReplyMode.SELF_ONLY, NOW);

      assertThat(bot.shouldReplyTo(true,  E164Phone.of("+5511999999999"))).isTrue();
      assertThat(bot.shouldReplyTo(false, E164Phone.of("+5511999999999"))).isFalse();
    }

    @Test
    void whitelistAcceptsFromMeOrAllowedNumbers() {
      Bot bot = newBot();
      bot.changeReplyMode(ReplyMode.WHITELIST, NOW);
      bot.replaceWhitelist(List.of(E164Phone.of("+5511999999999")), NOW);

      assertThat(bot.shouldReplyTo(true,  E164Phone.of("+999"))).isTrue();
      assertThat(bot.shouldReplyTo(false, E164Phone.of("+5511999999999"))).isTrue();
      assertThat(bot.shouldReplyTo(false, E164Phone.of("+12025550123"))).isFalse();
    }
  }

  @Nested
  class OrderCutoff {

    @Test
    void defaultsToDisabled() {
      Bot bot = newBot();
      assertThat(bot.orderCutoffEnabled()).isFalse();
      assertThat(bot.orderCutoffHour()).isEmpty();
      assertThat(bot.orderCutoffMinute()).isEmpty();
      assertThat(bot.orderCutoffTimezone()).isEmpty();
    }

    @Test
    void storesCutoffConfiguration() {
      Bot bot = newBot();
      bot.configureOrderCutoff(true, 10, 30, "Europe/Madrid", NOW);

      assertThat(bot.orderCutoffEnabled()).isTrue();
      assertThat(bot.orderCutoffHour()).contains(10);
      assertThat(bot.orderCutoffMinute()).contains(30);
      assertThat(bot.orderCutoffTimezone()).contains("Europe/Madrid");
    }

    @Test
    void enablingRequiresHour() {
      assertThatThrownBy(() -> newBot().configureOrderCutoff(true, null, 0, "Europe/Madrid", NOW))
          .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void enablingRequiresTimezone() {
      assertThatThrownBy(() -> newBot().configureOrderCutoff(true, 10, 0, " ", NOW))
          .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void rejectsHourOutOfRange() {
      assertThatThrownBy(() -> newBot().configureOrderCutoff(true, 24, 0, "Europe/Madrid", NOW))
          .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void rejectsMinuteOutOfRange() {
      assertThatThrownBy(() -> newBot().configureOrderCutoff(true, 10, 60, "Europe/Madrid", NOW))
          .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void rejectsUnknownTimezone() {
      assertThatThrownBy(() -> newBot().configureOrderCutoff(true, 10, 0, "Mars/Olympus", NOW))
          .isInstanceOf(IllegalArgumentException.class);
    }
  }

  @Nested
  class OperatingHours {

    private Map<DayOfWeek, DayHours> mondayToFriday() {
      Map<DayOfWeek, DayHours> schedule = new EnumMap<>(DayOfWeek.class);
      DayHours window = new DayHours(LocalTime.of(8, 0), LocalTime.of(18, 0));
      for (DayOfWeek d : List.of(
          DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY,
          DayOfWeek.THURSDAY, DayOfWeek.FRIDAY)) {
        schedule.put(d, window);
      }
      return schedule;
    }

    @Test
    void unconfiguredBotIsOpenEveryDayAndNextOpenDayIsIdentity() {
      Bot bot = newBot();

      assertThat(bot.operatingHoursEnabled()).isFalse();
      assertThat(bot.isOpenOn(DayOfWeek.SATURDAY)).isTrue();
      assertThat(bot.isOpenAt(LocalDateTime.of(2026, 4, 25, 3, 0))).isTrue();
      LocalDate saturday = LocalDate.of(2026, 4, 25);
      assertThat(bot.nextOpenDay(saturday)).isEqualTo(saturday);
    }

    @Test
    void mondayToFridayClosesWeekend() {
      Bot bot = newBot();
      bot.configureOperatingHours(true, "Europe/Madrid", mondayToFriday(), NOW);

      assertThat(bot.isOpenOn(DayOfWeek.FRIDAY)).isTrue();
      assertThat(bot.isOpenOn(DayOfWeek.SATURDAY)).isFalse();
      assertThat(bot.isOpenOn(DayOfWeek.SUNDAY)).isFalse();
    }

    @Test
    void nextOpenDaySkipsWeekendToMonday() {
      Bot bot = newBot();
      bot.configureOperatingHours(true, "Europe/Madrid", mondayToFriday(), NOW);

      // 2026-04-25 is a Saturday; 2026-04-26 Sunday; 2026-04-27 Monday.
      assertThat(bot.nextOpenDay(LocalDate.of(2026, 4, 25))).isEqualTo(LocalDate.of(2026, 4, 27));
      // From Friday's "tomorrow" (Saturday) → Monday.
      assertThat(bot.nextOpenDay(LocalDate.of(2026, 4, 24).plusDays(1)))
          .isEqualTo(LocalDate.of(2026, 4, 27));
    }

    @Test
    void isOpenAtRespectsWindowEdges() {
      Bot bot = newBot();
      bot.configureOperatingHours(true, "Europe/Madrid", mondayToFriday(), NOW);
      LocalDate monday = LocalDate.of(2026, 4, 27);

      assertThat(bot.isOpenAt(monday.atTime(8, 0))).isTrue();   // open inclusive
      assertThat(bot.isOpenAt(monday.atTime(17, 59))).isTrue();
      assertThat(bot.isOpenAt(monday.atTime(18, 0))).isFalse(); // close exclusive
      assertThat(bot.isOpenAt(monday.atTime(7, 59))).isFalse();
      assertThat(bot.isOpenAt(LocalDate.of(2026, 4, 25).atTime(12, 0))).isFalse(); // Saturday
    }

    @Test
    void disablingRevertsToOpenAlways() {
      Bot bot = newBot();
      bot.configureOperatingHours(true, "Europe/Madrid", mondayToFriday(), NOW);
      bot.configureOperatingHours(false, null, null, NOW);

      assertThat(bot.operatingHoursEnabled()).isFalse();
      assertThat(bot.operatingHours()).isEmpty();
      assertThat(bot.isOpenOn(DayOfWeek.SATURDAY)).isTrue();
    }

    @Test
    void enablingWithNoOpenDaysIsRejected() {
      assertThatThrownBy(() -> newBot().configureOperatingHours(
              true, "Europe/Madrid", new EnumMap<>(DayOfWeek.class), NOW))
          .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void enablingWithoutTimezoneIsRejected() {
      assertThatThrownBy(() -> newBot().configureOperatingHours(true, " ", mondayToFriday(), NOW))
          .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void rejectsUnknownTimezone() {
      assertThatThrownBy(() -> newBot().configureOperatingHours(
              true, "Mars/Olympus", mondayToFriday(), NOW))
          .isInstanceOf(IllegalArgumentException.class);
    }
  }

  @Nested
  class VacationMode {

    private final Instant t0 = Instant.parse("2026-08-05T08:00:00Z");

    private Bot botOnVacation() {
      Bot bot = newBot();
      bot.configureVacationMode(
          true,
          LocalDate.of(2026, 8, 6),
          LocalDate.of(2026, 8, 31),
          "Europe/Madrid",
          "Volvemos el 1 de septiembre",
          t0);
      return bot;
    }

    private Map<DayOfWeek, DayHours> weekdaySchedule() {
      Map<DayOfWeek, DayHours> schedule = new EnumMap<>(DayOfWeek.class);
      DayHours hours = new DayHours(LocalTime.of(10, 0), LocalTime.of(15, 0));
      for (DayOfWeek day : List.of(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY,
          DayOfWeek.THURSDAY, DayOfWeek.FRIDAY)) {
        schedule.put(day, hours);
      }
      return schedule;
    }

    @Test
    void onVacationOnlyWithinTheWindowInTheWindowsZone() {
      Bot bot = botOnVacation();
      // 2026-08-05 23:30 UTC is already 2026-08-06 in Madrid (UTC+2) — the first closed day.
      assertThat(bot.onVacationAt(Instant.parse("2026-08-05T23:30:00Z"))).isTrue();
      assertThat(bot.onVacationAt(Instant.parse("2026-08-05T08:00:00Z"))).isFalse();
      assertThat(bot.onVacationAt(Instant.parse("2026-08-20T10:00:00Z"))).isTrue();
      // 2026-09-01 00:30 Madrid == 2026-08-31 22:30 UTC: still the last closed day.
      assertThat(bot.onVacationAt(Instant.parse("2026-08-31T21:00:00Z"))).isTrue();
      assertThat(bot.onVacationAt(Instant.parse("2026-09-01T10:00:00Z"))).isFalse();
    }

    @Test
    void disabledVacationIsNeverActive() {
      Bot bot = botOnVacation();
      bot.configureVacationMode(false, null, null, null, null, t0);
      assertThat(bot.vacationEnabled()).isFalse();
      assertThat(bot.vacation()).isEmpty();
      assertThat(bot.onVacationAt(Instant.parse("2026-08-20T10:00:00Z"))).isFalse();
    }

    @Test
    void nextOpenDayJumpsPastAClosureLongerThanTheSevenDayLookahead() {
      Bot bot = botOnVacation();
      // 26-day closure: the old 7-day cap would give up and return the input unchanged.
      assertThat(bot.nextOpenDay(LocalDate.of(2026, 8, 10))).isEqualTo(LocalDate.of(2026, 9, 1));
    }

    @Test
    void nextOpenDayAppliesTheWeeklyGridAfterTheVacationJump() {
      Bot bot = botOnVacation();
      // Closed Sat/Sun. Return date 2026-09-01 is a Tuesday, so it stands.
      bot.configureOperatingHours(true, "Europe/Madrid", weekdaySchedule(), t0);
      assertThat(bot.nextOpenDay(LocalDate.of(2026, 8, 10))).isEqualTo(LocalDate.of(2026, 9, 1));

      // Shift the closure so the return day lands on a Saturday: it must roll to the Monday.
      bot.configureVacationMode(
          true, LocalDate.of(2026, 8, 6), LocalDate.of(2026, 9, 4), "Europe/Madrid", null, t0);
      assertThat(bot.nextOpenDay(LocalDate.of(2026, 8, 10))).isEqualTo(LocalDate.of(2026, 9, 7));
    }

    @Test
    void nextOpenDayDoesNotLandOnTheFirstClosedDay() {
      Bot bot = newBot();
      bot.configureOperatingHours(true, "Europe/Madrid", weekdaySchedule(), t0);
      bot.configureVacationMode(
          true, LocalDate.of(2026, 8, 10), LocalDate.of(2026, 8, 21), "Europe/Madrid", null, t0);
      // Saturday before a Monday-start closure: must not return the Monday.
      assertThat(bot.nextOpenDay(LocalDate.of(2026, 8, 8))).isEqualTo(LocalDate.of(2026, 8, 24));
    }

    @Test
    void nextOpenDayJumpsEvenWithoutOperatingHours() {
      Bot bot = botOnVacation();
      assertThat(bot.operatingHoursEnabled()).isFalse();
      assertThat(bot.nextOpenDay(LocalDate.of(2026, 8, 10))).isEqualTo(LocalDate.of(2026, 9, 1));
    }

    @Test
    void nextOpenDayIsUnchangedOutsideTheWindow() {
      Bot bot = botOnVacation();
      assertThat(bot.nextOpenDay(LocalDate.of(2026, 8, 5))).isEqualTo(LocalDate.of(2026, 8, 5));
      assertThat(bot.nextOpenDay(LocalDate.of(2026, 9, 2))).isEqualTo(LocalDate.of(2026, 9, 2));
    }

    @Test
    void nextOpenDayWithVacationDisabledMatchesTodaysBehaviour() {
      Bot bot = newBot();
      bot.configureOperatingHours(true, "Europe/Madrid", weekdaySchedule(), t0);
      // Saturday 2026-08-08 -> Monday 2026-08-10, exactly as before this feature.
      assertThat(bot.nextOpenDay(LocalDate.of(2026, 8, 8))).isEqualTo(LocalDate.of(2026, 8, 10));
    }

    @Test
    void closedForDeliveryDuringTheWindow() {
      Bot bot = botOnVacation();
      assertThat(bot.isOpenAt(LocalDateTime.of(2026, 8, 20, 11, 0))).isFalse();
      assertThat(bot.isOpenAt(LocalDateTime.of(2026, 9, 1, 11, 0))).isTrue();
    }

    @Test
    void rejectsEnablingWithoutBothDates() {
      Bot bot = newBot();
      assertThatThrownBy(() -> bot.configureVacationMode(
              true, LocalDate.of(2026, 8, 6), null, "Europe/Madrid", null, t0))
          .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void rejectsUnknownTimezoneWhenEnabling() {
      Bot bot = newBot();
      assertThatThrownBy(() -> bot.configureVacationMode(
              true, LocalDate.of(2026, 8, 6), LocalDate.of(2026, 8, 31), "Mars/Olympus", null, t0))
          .isInstanceOf(IllegalArgumentException.class)
          .hasMessageContaining("timezone");
    }

    /** A blank timezone inherits the bot's existing business zone, so the owner never hand-types
     *  an IANA id — and, more importantly, the closure is then read on the same clock isOpenAt and
     *  the cutoff already use, instead of a second zone that can disagree at day boundaries. */
    @Test
    void blankTimezoneInheritsTheOperatingHoursZone() {
      Bot bot = newBot();
      bot.configureOperatingHours(true, "Europe/Madrid", weekdaySchedule(), t0);

      bot.configureVacationMode(
          true, LocalDate.of(2026, 8, 6), LocalDate.of(2026, 8, 31), "  ", null, t0);

      assertThat(bot.vacation().orElseThrow().zone()).isEqualTo(ZoneId.of("Europe/Madrid"));
    }

    @Test
    void blankTimezoneFallsBackToTheCutoffThenTheReminderZone() {
      Bot cutoffOnly = newBot();
      cutoffOnly.configureOrderCutoff(true, 10, 0, "Europe/Madrid", t0);
      cutoffOnly.configureVacationMode(
          true, LocalDate.of(2026, 8, 6), LocalDate.of(2026, 8, 31), null, null, t0);
      assertThat(cutoffOnly.vacation().orElseThrow().zone()).isEqualTo(ZoneId.of("Europe/Madrid"));

      Bot reminderOnly = newBot();
      reminderOnly.configureDailyReminder(true, "America/Sao_Paulo", "menu", t0);
      reminderOnly.configureVacationMode(
          true, LocalDate.of(2026, 8, 6), LocalDate.of(2026, 8, 31), null, null, t0);
      assertThat(reminderOnly.vacation().orElseThrow().zone())
          .isEqualTo(ZoneId.of("America/Sao_Paulo"));
    }

    @Test
    void anExplicitTimezoneStillWinsOverTheInheritedOne() {
      Bot bot = newBot();
      bot.configureOperatingHours(true, "Europe/Madrid", weekdaySchedule(), t0);

      bot.configureVacationMode(
          true, LocalDate.of(2026, 8, 6), LocalDate.of(2026, 8, 31), "America/Sao_Paulo", null, t0);

      assertThat(bot.vacation().orElseThrow().zone()).isEqualTo(ZoneId.of("America/Sao_Paulo"));
    }

    /** With no feature zone configured the vacation inherits the bot's own business timezone
     *  (V104) — every bot has one, so there is always something to inherit. */
    @Test
    void aBlankTimezoneInheritsTheBotTimezoneWhenNoFeatureZoneIsSet() {
      Bot bot = newBot();
      bot.configureVacationMode(
          true, LocalDate.of(2026, 8, 6), LocalDate.of(2026, 8, 31), null, null, t0);
      assertThat(bot.vacation().orElseThrow().zone()).isEqualTo(ZoneId.of(Bot.DEFAULT_TIMEZONE));
    }
  }

  @Nested
  class ReferralCampaign {

    private static final ReferralCampaignSettings SETTINGS = new ReferralCampaignSettings(
        true, 10, 10, 10, 25, "referral_reward", true, 10, "un menú del lunes gratis", "+34",
        "monday_menu_reward");

    @Test
    void rejectedWhenReferralCapabilityNotProvisioned() {
      assertThatThrownBy(() -> newBot().configureReferralCampaign(SETTINGS, NOW))
          .isInstanceOf(CapabilityNotProvisionedException.class);
    }

    @Test
    void appliedWhenReferralCapabilityProvisioned() {
      Bot bot = newBot();
      bot.setCapabilities(List.of(Bot.CAPABILITY_REFERRAL), NOW);
      bot.configureReferralCampaign(SETTINGS, NOW);
      assertThat(bot.referralCampaign().enabled()).isTrue();
    }
  }

  @Nested
  class NextMenuDateFor {

    // 2026-06-16 is a Tuesday and 2026-06-17 a Wednesday — the real dates from the bug report.
    private static final LocalDate TUE_JUN_16 = LocalDate.parse("2026-06-16");
    private static final LocalDate WED_JUN_17 = LocalDate.parse("2026-06-17");

    private Bot botWithWeeklyMenu() {
      Bot bot = newBot();
      Map<DayOfWeek, String> weekly = new EnumMap<>(DayOfWeek.class);
      weekly.put(DayOfWeek.TUESDAY, "Feijoada Leve");
      weekly.put(DayOfWeek.WEDNESDAY, "Macarrão à Bolonhesa");
      bot.setDailyReminderValues(weekly, Map.of(), NOW);
      return bot;
    }

    @Test
    void resolvesTheDishWeekdayFromTheMenu() {
      assertThat(botWithWeeklyMenu().nextValueDateFor("Feijoada Leve", TUE_JUN_16, 30))
          .contains(TUE_JUN_16);
    }

    @Test
    void fromAWednesdayPicksTheNextTuesdayNotTheNextDay() {
      // The bug: scheduling on a Wednesday, the model put feijoada on Thursday-ish (one day off).
      // The menu lookup lands on the next actual feijoada Tuesday, 2026-06-23.
      assertThat(botWithWeeklyMenu().nextValueDateFor("Feijoada Leve", WED_JUN_17, 30))
          .contains(LocalDate.parse("2026-06-23"));
    }

    @Test
    void matchesDishNameCaseInsensitively() {
      assertThat(botWithWeeklyMenu().nextValueDateFor("  feijoada LEVE ", WED_JUN_17, 30))
          .contains(LocalDate.parse("2026-06-23"));
    }

    @Test
    void perDateOverrideWinsOverTheWeeklyRotation() {
      Bot bot = botWithWeeklyMenu();
      Map<DayOfWeek, String> weekly = new EnumMap<>(DayOfWeek.class);
      weekly.put(DayOfWeek.TUESDAY, "Feijoada Leve");
      bot.setDailyReminderValues(weekly, Map.of(WED_JUN_17, "Feijoada Leve"), NOW);
      assertThat(bot.nextValueDateFor("Feijoada Leve", WED_JUN_17, 30)).contains(WED_JUN_17);
    }

    @Test
    void emptyWhenDishNotOnTheMenu() {
      assertThat(botWithWeeklyMenu().nextValueDateFor("Sushi", WED_JUN_17, 30)).isEmpty();
    }

    @Test
    void emptyForBlankDish() {
      assertThat(botWithWeeklyMenu().nextValueDateFor("  ", WED_JUN_17, 30)).isEmpty();
    }
  }

  @Nested
  class RationPriceFor {

    private static final LocalDate TUE_JUN_16 = LocalDate.parse("2026-06-16");
    private static final LocalDate WED_JUN_17 = LocalDate.parse("2026-06-17");

    private Bot prepayBot() {
      Bot bot = newBot();
      bot.configureBatchPrepay(true, 1000L, null, NOW); // flat €10 fallback
      return bot;
    }

    @Test
    void fallsBackToTheFlatPriceWhenNoPerDishPrice() {
      assertThat(prepayBot().rationPriceFor(TUE_JUN_16)).contains(1000L);
    }

    @Test
    void weekdayPriceWinsOverTheFlatPrice() {
      Bot bot = prepayBot();
      Map<DayOfWeek, Long> weekly = new EnumMap<>(DayOfWeek.class);
      weekly.put(DayOfWeek.TUESDAY, 1200L);
      bot.setDailyReminderPrices(weekly, Map.of(), NOW);
      assertThat(bot.rationPriceFor(TUE_JUN_16)).contains(1200L);   // Tuesday → per-day price
      assertThat(bot.rationPriceFor(WED_JUN_17)).contains(1000L);   // Wednesday → flat fallback
    }

    @Test
    void perDateOverridePriceWinsOverWeekdayAndFlat() {
      Bot bot = prepayBot();
      Map<DayOfWeek, Long> weekly = new EnumMap<>(DayOfWeek.class);
      weekly.put(DayOfWeek.WEDNESDAY, 1100L);
      bot.setDailyReminderPrices(weekly, Map.of(WED_JUN_17, 1500L), NOW);
      assertThat(bot.rationPriceFor(WED_JUN_17)).contains(1500L);
    }

    @Test
    void emptyWhenPrepayHasNoFlatPrice() {
      assertThat(newBot().rationPriceFor(TUE_JUN_16)).isEmpty();
    }

    @Test
    void rejectsAPriceBelowTheBizumFloor() {
      Bot bot = prepayBot();
      Map<DayOfWeek, Long> weekly = new EnumMap<>(DayOfWeek.class);
      weekly.put(DayOfWeek.TUESDAY, 10L); // below MIN_PREPAY_PRICE_MINOR (50)
      assertThatThrownBy(() -> bot.setDailyReminderPrices(weekly, Map.of(), NOW))
          .isInstanceOf(IllegalArgumentException.class);
    }
  }

  @Nested
  class AdminPhoneLink {

    @Test
    void linkAdminPhoneBindsDigitsAndVerifiedAt() {
      Bot bot = newBot();
      assertThat(bot.hasVerifiedAdminPhone()).isFalse();

      bot.linkAdminPhone("34670111222", NOW);

      assertThat(bot.hasVerifiedAdminPhone()).isTrue();
      assertThat(bot.adminPhone()).contains("34670111222");
      assertThat(bot.adminPhoneVerifiedAt()).contains(NOW);
    }

    @Test
    void linkAdminPhoneRejectsNonDigits() {
      Bot bot = newBot();
      assertThatThrownBy(() -> bot.linkAdminPhone("+34 670", NOW))
          .isInstanceOf(IllegalArgumentException.class);
      assertThatThrownBy(() -> bot.linkAdminPhone(" ", NOW))
          .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void unlinkAdminPhoneClearsBoth() {
      Bot bot = newBot();
      bot.linkAdminPhone("34670111222", NOW);

      bot.unlinkAdminPhone(NOW.plusSeconds(60));

      assertThat(bot.hasVerifiedAdminPhone()).isFalse();
      assertThat(bot.adminPhone()).isEmpty();
      assertThat(bot.adminPhoneVerifiedAt()).isEmpty();
    }
  }

  @Nested
  class BusinessProfileFacts {

    private BusinessProfile withSite(String site) {
      return new BusinessProfile(site, "Meal prep", "C/ Major 12", "Castelló", "12001",
          null, "ana", null);
    }

    @Test
    void aNewBotHasAnEmptyProfileAndNoWebsiteKnowledge() {
      Bot bot = newBot();
      assertThat(bot.businessProfile()).isEqualTo(BusinessProfile.EMPTY);
      assertThat(bot.websiteKnowledge()).isEqualTo(WebsiteKnowledge.NONE);
    }

    @Test
    void settingAWebsiteQueuesAFetch() {
      Bot bot = newBot();
      bot.setBusinessProfile(withSite("https://ana.example"), NOW);
      assertThat(bot.websiteKnowledge().status()).isEqualTo(WebsiteKnowledgeStatus.PENDING);
      assertThat(bot.websiteKnowledge().requestedAt()).isEqualTo(NOW);
      assertThat(bot.updatedAt()).isEqualTo(NOW);
    }

    @Test
    void savingTheSameWebsiteAgainKeepsTheBrief() {
      Bot bot = newBot();
      bot.setBusinessProfile(withSite("https://ana.example"), NOW);
      bot.completeWebsiteFetch("We sell meal prep.", NOW.plusSeconds(60));
      bot.setBusinessProfile(new BusinessProfile("https://ana.example", "New description",
          null, null, null, null, null, null), NOW.plusSeconds(120));
      assertThat(bot.websiteKnowledge().isReady()).isTrue();
      assertThat(bot.websiteKnowledge().brief()).isEqualTo("We sell meal prep.");
    }

    @Test
    void changingTheWebsiteDropsTheOldBriefAndQueuesAgain() {
      Bot bot = newBot();
      bot.setBusinessProfile(withSite("https://ana.example"), NOW);
      bot.completeWebsiteFetch("old", NOW.plusSeconds(60));
      bot.setBusinessProfile(withSite("https://other.example"), NOW.plusSeconds(120));
      assertThat(bot.websiteKnowledge().status()).isEqualTo(WebsiteKnowledgeStatus.PENDING);
      assertThat(bot.websiteKnowledge().brief()).isNull();
      assertThat(bot.websiteKnowledge().requestedAt()).isEqualTo(NOW.plusSeconds(120));
    }

    @Test
    void clearingTheWebsiteClearsTheKnowledge() {
      Bot bot = newBot();
      bot.setBusinessProfile(withSite("https://ana.example"), NOW);
      bot.setBusinessProfile(withSite(null), NOW.plusSeconds(1));
      assertThat(bot.websiteKnowledge()).isEqualTo(WebsiteKnowledge.NONE);
    }

    @Test
    void failuresLandOnTheRowTruncated() {
      Bot bot = newBot();
      bot.setBusinessProfile(withSite("https://ana.example"), NOW);
      bot.failWebsiteFetch("e".repeat(700), NOW.plusSeconds(5));
      assertThat(bot.websiteKnowledge().status()).isEqualTo(WebsiteKnowledgeStatus.FAILED);
      assertThat(bot.websiteKnowledge().error()).hasSize(500);
      assertThat(bot.websiteKnowledge().fetchedAt()).isEqualTo(NOW.plusSeconds(5));
    }

    @Test
    void refreshRequiresAWebsite() {
      Bot bot = newBot();
      assertThatThrownBy(() -> bot.requestWebsiteRefresh(NOW))
          .isInstanceOf(IllegalStateException.class);
      bot.setBusinessProfile(withSite("https://ana.example"), NOW);
      bot.completeWebsiteFetch("brief", NOW.plusSeconds(1));
      bot.requestWebsiteRefresh(NOW.plusSeconds(2));
      assertThat(bot.websiteKnowledge().isPending()).isTrue();
      assertThat(bot.websiteKnowledge().requestedAt()).isEqualTo(NOW.plusSeconds(2));
    }

    @Test
    void theWebsiteHostIsTheOnlyKnowledgeHostname() {
      Bot bot = newBot();
      bot.setBusinessProfile(withSite("https://ana.example/"), NOW);
      assertThat(bot.knowledgeHostnames()).containsExactly("ana.example");
      bot.setBusinessProfile(withSite("https://shop.example"), NOW);
      assertThat(bot.knowledgeHostnames()).containsExactly("shop.example");
    }

    @Test
    void restoreBypassesTheQueueAndTheClock() {
      Bot bot = newBot();
      WebsiteKnowledge ready = WebsiteKnowledge.pending(NOW).ready("brief", NOW.plusSeconds(1));
      bot.restoreBusinessProfile(withSite("https://ana.example"), ready);
      assertThat(bot.websiteKnowledge()).isEqualTo(ready);
      assertThat(bot.updatedAt()).isEqualTo(NOW);
    }
  }
}
