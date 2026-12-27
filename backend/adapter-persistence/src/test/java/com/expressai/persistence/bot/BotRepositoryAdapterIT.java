package com.expressai.persistence.bot;

import static org.assertj.core.api.Assertions.assertThat;

import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.UserRepository;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.User;
import com.expressai.domain.enums.BotStatus;
import com.expressai.domain.enums.ReplyMode;
import com.expressai.domain.enums.WebsiteKnowledgeStatus;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.BusinessProfile;
import com.expressai.domain.valuetype.E164Phone;
import com.expressai.domain.valuetype.Email;
import com.expressai.domain.valuetype.VacationWindow;
import com.expressai.domain.valuetype.WebsiteKnowledge;
import com.expressai.persistence.AbstractPostgresIntegrationTest;
import com.expressai.persistence.user.UserRepositoryAdapter;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase.Replace;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.context.annotation.Import;

@DataJpaTest
@AutoConfigureTestDatabase(replace = Replace.NONE)
@Import({BotRepositoryAdapter.class, UserRepositoryAdapter.class})
class BotRepositoryAdapterIT extends AbstractPostgresIntegrationTest {

  private static final Instant T0 =
      Instant.parse("2026-04-27T10:00:00Z").truncatedTo(ChronoUnit.MICROS);

  @Autowired BotRepository bots;
  @Autowired UserRepository users;
  @Autowired TestEntityManager entityManager;

  private UserId ownerId;

  @BeforeEach
  void seedOwner() {
    ownerId = UserId.of("u_owner_" + System.nanoTime());
    users.save(User.newSignup(ownerId, Email.of(ownerId.value() + "@example.com"), T0));
  }

  @Test
  void adminPhoneLinkRoundTrips() {
    Bot bot = Bot.create(BotId.of("b_admin_" + System.nanoTime()), ownerId, "B", "p", T0);
    bot.linkAdminPhone("34670111222", T0);

    bots.save(bot);
    Bot reloaded = bots.findById(bot.id()).orElseThrow();

    assertThat(reloaded.hasVerifiedAdminPhone()).isTrue();
    assertThat(reloaded.adminPhone()).contains("34670111222");
    assertThat(reloaded.adminPhoneVerifiedAt()).contains(T0);

    reloaded.unlinkAdminPhone(T0.plusSeconds(60));
    bots.save(reloaded);
    assertThat(bots.findById(bot.id()).orElseThrow().hasVerifiedAdminPhone()).isFalse();
  }

  @Test
  void savesAndReloadsFreshlyCreatedBot() {
    Bot bot = Bot.create(BotId.of("b_1"), ownerId, "Concierge", "Friendly host", T0);

    bots.save(bot);
    Bot reloaded = bots.findById(BotId.of("b_1")).orElseThrow();

    assertThat(reloaded.id()).isEqualTo(BotId.of("b_1"));
    assertThat(reloaded.ownerId()).isEqualTo(ownerId);
    assertThat(reloaded.name()).isEqualTo("Concierge");
    assertThat(reloaded.personality()).isEqualTo("Friendly host");
    assertThat(reloaded.status()).isEqualTo(BotStatus.CREATED);
    assertThat(reloaded.replyMode()).isEqualTo(ReplyMode.WHITELIST);
    assertThat(reloaded.language()).isEqualTo("es");
    assertThat(reloaded.timezone()).isEqualTo("Europe/Madrid");
    assertThat(reloaded.whitelist()).isEmpty();
    assertThat(reloaded.emailAllowlist()).isEmpty();
    assertThat(reloaded.dailyMessageLimit()).isEmpty();
  }

  @Test
  void persistsAllListAndScalarSettings() {
    Bot bot = Bot.create(BotId.of("b_2"), ownerId, "Concierge", "Friendly host", T0);
    Instant t1 = T0.plusSeconds(60);
    bot.attachWhatsappPhoneNumber("PHONE_NUMBER_ID_b2", "+15551234567", t1);
    bot.changeReplyMode(ReplyMode.WHITELIST, t1);
    bot.replaceWhitelist(List.of(E164Phone.of("+5511999999999"), E164Phone.of("+14155550100")), t1);
    bot.replaceEmailAllowlist(List.of(Email.of("ops@example.com"), Email.of("alerts@example.com")), t1);
    bot.setDailyMessageLimit(100, t1);
    bot.setLanguage("en", t1);
    bot.setNotificationEmail(Email.of("notify@example.com"), t1);
    bot.changeAvatar("https://cdn.example.com/avatar.png", t1);
    bot.configureBatchPreorder(true, 10, t1);
    bot.configureBatchPrepay(true, 1000L, 200L, t1);
    bot.setBatchPickupAddress("Calle Alicante, 18", t1);
    bot.setCheckoutPaymentMethods(List.of("bizum"), t1);

    bots.save(bot);
    Bot reloaded = bots.findById(BotId.of("b_2")).orElseThrow();

    assertThat(reloaded.status()).isEqualTo(BotStatus.CONNECTED);
    assertThat(reloaded.whatsappPhoneNumberId()).hasValue("PHONE_NUMBER_ID_b2");
    assertThat(reloaded.whatsappNumber()).hasValue("+15551234567");
    assertThat(reloaded.replyMode()).isEqualTo(ReplyMode.WHITELIST);
    assertThat(reloaded.whitelist()).extracting(E164Phone::value)
        .containsExactly("+5511999999999", "+14155550100");
    assertThat(reloaded.emailAllowlist()).extracting(Email::value)
        .containsExactly("ops@example.com", "alerts@example.com");
    assertThat(reloaded.dailyMessageLimit()).hasValue(100);
    assertThat(reloaded.language()).isEqualTo("en");
    assertThat(reloaded.notificationEmail().map(Email::value)).hasValue("notify@example.com");
    assertThat(reloaded.avatarUrl()).hasValue("https://cdn.example.com/avatar.png");
    assertThat(reloaded.batchPrepayEnabled()).isTrue();
    assertThat(reloaded.batchPrepayPriceMinor()).hasValue(1000L);
    assertThat(reloaded.batchPrepayDeliveryFeeMinor()).hasValue(200L);
    assertThat(reloaded.batchPickupAddress()).hasValue("Calle Alicante, 18");
    assertThat(reloaded.checkoutPaymentMethods()).containsExactly("bizum");
    assertThat(reloaded.updatedAt()).isEqualTo(t1);
  }

  @Test
  void findByOwnerReturnsOnlyOwnerBots() {
    UserId otherOwner = UserId.of("u_other_" + System.nanoTime());
    users.save(User.newSignup(otherOwner, Email.of(otherOwner.value() + "@example.com"), T0));

    bots.save(Bot.create(BotId.of("b_a"), ownerId, "A", "p", T0));
    bots.save(Bot.create(BotId.of("b_b"), ownerId, "B", "p", T0));
    bots.save(Bot.create(BotId.of("b_c"), otherOwner, "C", "p", T0));

    assertThat(bots.findByOwner(ownerId)).extracting(Bot::id)
        .containsExactlyInAnyOrder(BotId.of("b_a"), BotId.of("b_b"));
    assertThat(bots.findByOwner(otherOwner)).extracting(Bot::id)
        .containsExactly(BotId.of("b_c"));
  }

  @Test
  void findByWhatsappPhoneNumberIdLooksUpUniqueBinding() {
    Bot bot = Bot.create(BotId.of("b_3"), ownerId, "X", "p", T0);
    bot.attachWhatsappPhoneNumber("PHONE_NUMBER_ID_b3", "+15551110000", T0);
    bots.save(bot);

    Bot reloaded = bots.findByWhatsappPhoneNumberId("PHONE_NUMBER_ID_b3").orElseThrow();
    assertThat(reloaded.id()).isEqualTo(BotId.of("b_3"));
    assertThat(bots.findByWhatsappPhoneNumberId("missing-phone-number-id")).isEmpty();
  }

  @Test
  void deleteRemovesTheBot() {
    bots.save(Bot.create(BotId.of("b_4"), ownerId, "Z", "p", T0));

    bots.delete(BotId.of("b_4"));

    assertThat(bots.findById(BotId.of("b_4"))).isEmpty();
  }

  @Test
  void persistsCoexistenceFlagRoundTrip() {
    Bot bot = Bot.create(BotId.of("b_coex"), ownerId, "Coex", "p", T0);
    bot.attachWhatsappPhoneNumber("PNID_COEX", "+34600111222", T0);
    bot.setWhatsappBusinessAccountId("WABA_COEX", T0);
    bot.setCoexistence(true, T0);
    bots.save(bot);

    Bot reloaded = bots.findById(BotId.of("b_coex")).orElseThrow();
    assertThat(reloaded.isCoexistence()).isTrue();
    assertThat(reloaded.whatsappBusinessAccountId()).contains("WABA_COEX");
    assertThat(reloaded.status()).isEqualTo(BotStatus.CONNECTED);
  }

  @Test
  void unregisteredQueryExcludesCoexistenceBots() {
    // A coexistence number is registered by the embedded-signup device-link, so the auto-register
    // runner must never pick it up. Exercises the derived query name and the AndCoexistenceFalse guard.
    Bot coex = Bot.create(BotId.of("b_coex2"), ownerId, "Coex", "p", T0);
    coex.attachWhatsappPhoneNumber("PNID_COEX2", null, T0);
    coex.setCoexistence(true, T0);
    bots.save(coex);

    assertThat(bots.findUnregisteredWhatsappBots())
        .extracting(b -> b.id())
        .doesNotContain(BotId.of("b_coex2"));
  }

  @Test
  void findAllWithCapabilityMatchesJsonbContainment() {
    Bot planner = Bot.create(BotId.of("b_cap_planner"), ownerId, "Ana", "p", T0);
    planner.setCapabilities(
        List.of(Bot.CAPABILITY_MEAL_PLANNER, Bot.CAPABILITY_REFERRAL), T0);
    Bot referralOnly = Bot.create(BotId.of("b_cap_ref"), ownerId, "Ref", "p", T0);
    referralOnly.setCapabilities(List.of(Bot.CAPABILITY_REFERRAL), T0);
    Bot none = Bot.create(BotId.of("b_cap_none"), ownerId, "None", "p", T0);
    bots.save(planner);
    bots.save(referralOnly);
    bots.save(none);

    assertThat(bots.findAllWithCapability(Bot.CAPABILITY_MEAL_PLANNER))
        .extracting(Bot::id)
        .containsExactly(BotId.of("b_cap_planner"));
    assertThat(bots.findAllWithCapability(Bot.CAPABILITY_REFERRAL))
        .extracting(Bot::id)
        .containsExactlyInAnyOrder(BotId.of("b_cap_planner"), BotId.of("b_cap_ref"));
  }

  @Test
  void round_trips_vacation_mode() {
    Bot bot = Bot.create(BotId.of("b_vac1"), ownerId, "Vacay", "p", T0);
    bot.configureVacationMode(
        true,
        LocalDate.of(2026, 8, 6),
        LocalDate.of(2026, 8, 31),
        "Europe/Madrid",
        "Volvemos el 1 de septiembre",
        Instant.parse("2026-08-05T08:00:00Z"));
    bots.save(bot);

    Bot reloaded = bots.findById(bot.id()).orElseThrow();
    assertThat(reloaded.vacationEnabled()).isTrue();
    VacationWindow window = reloaded.vacation().orElseThrow();
    assertThat(window.start()).isEqualTo(LocalDate.of(2026, 8, 6));
    assertThat(window.end()).isEqualTo(LocalDate.of(2026, 8, 31));
    assertThat(window.zone()).isEqualTo(ZoneId.of("Europe/Madrid"));
    assertThat(window.note()).isEqualTo("Volvemos el 1 de septiembre");
    assertThat(reloaded.onVacationAt(Instant.parse("2026-08-20T10:00:00Z"))).isTrue();
  }

  @Test
  void round_trips_a_bot_with_no_vacation() {
    Bot bot = Bot.create(BotId.of("b_vac2"), ownerId, "Vacay", "p", T0);
    bots.save(bot);

    Bot reloaded = bots.findById(bot.id()).orElseThrow();
    assertThat(reloaded.vacationEnabled()).isFalse();
    assertThat(reloaded.vacation()).isEmpty();
  }

  /** toDomain guarded the two dates but not the timezone, so a row with both dates set and a null
   *  vacation_timezone threw inside configureVacationMode — the bot then failed to LOAD AT ALL,
   *  a total outage for that bot rather than a degraded feature. Hand-written production SQL is a
   *  norm here, so such a row is reachable. Degrade to "no closure", like the dates already do. */
  @Test
  void a_row_with_dates_but_no_timezone_loads_with_the_closure_off() {
    Bot bot = Bot.create(BotId.of("b_vac3"), ownerId, "Vacay", "p", T0);
    bot.configureVacationMode(
        true,
        LocalDate.of(2026, 8, 6),
        LocalDate.of(2026, 8, 31),
        "Europe/Madrid",
        null,
        Instant.parse("2026-08-05T08:00:00Z"));
    bots.save(bot);
    entityManager.flush();
    entityManager.getEntityManager()
        .createNativeQuery("update bots set vacation_timezone = null where id = :id")
        .setParameter("id", "b_vac3")
        .executeUpdate();
    entityManager.clear();

    Bot reloaded = bots.findById(BotId.of("b_vac3")).orElseThrow();

    assertThat(reloaded.vacationEnabled()).isFalse();
    assertThat(reloaded.vacation()).isEmpty();
  }

  @Test
  void roundTripsTheBusinessProfileAndWebsiteKnowledge() {
    Bot bot = Bot.create(BotId.of("b_bp"), ownerId, "Ana", "Friendly", T0);
    bot.setBusinessProfile(new BusinessProfile("https://ana.example", "Meal prep in Castelló",
        "C/ Major 12", "Castelló de la Plana", "12001", "+34964123456", "ana",
        "https://maps.app.goo.gl/abc"), T0);
    bot.completeWebsiteFetch("We cook. Prices from 7€.", T0.plusSeconds(30));
    bots.save(bot);

    Bot reloaded = bots.findById(BotId.of("b_bp")).orElseThrow();
    assertThat(reloaded.businessProfile()).isEqualTo(bot.businessProfile());
    assertThat(reloaded.websiteKnowledge().status()).isEqualTo(WebsiteKnowledgeStatus.READY);
    assertThat(reloaded.websiteKnowledge().brief()).isEqualTo("We cook. Prices from 7€.");
    assertThat(reloaded.websiteKnowledge().requestedAt()).isEqualTo(T0);
    assertThat(reloaded.websiteKnowledge().fetchedAt()).isEqualTo(T0.plusSeconds(30));
    assertThat(reloaded.knowledgeHostnames()).contains("ana.example");
  }

  @Test
  void aBotWithoutAProfileReloadsAsEmptyAndNone() {
    Bot bot = Bot.create(BotId.of("b_np"), ownerId, "Ana", "Friendly", T0);
    bots.save(bot);
    Bot reloaded = bots.findById(BotId.of("b_np")).orElseThrow();
    assertThat(reloaded.businessProfile()).isEqualTo(BusinessProfile.EMPTY);
    assertThat(reloaded.websiteKnowledge()).isEqualTo(WebsiteKnowledge.NONE);
  }

  @Test
  void findsStalePendingWebsiteFetchesOldestFirst() {
    Bot old = Bot.create(BotId.of("b_old"), ownerId, "Old", "p", T0);
    old.setBusinessProfile(new BusinessProfile("https://old.example", null, null, null, null, null, null, null), T0);
    Bot fresh = Bot.create(BotId.of("b_fresh"), ownerId, "Fresh", "p", T0);
    fresh.setBusinessProfile(new BusinessProfile("https://fresh.example", null, null, null, null, null, null, null), T0.plusSeconds(600));
    Bot done = Bot.create(BotId.of("b_done"), ownerId, "Done", "p", T0);
    done.setBusinessProfile(new BusinessProfile("https://done.example", null, null, null, null, null, null, null), T0);
    done.completeWebsiteFetch("brief", T0.plusSeconds(10));
    bots.save(old);
    bots.save(fresh);
    bots.save(done);

    List<Bot> stale = bots.findWebsiteKnowledgePendingBefore(T0.plusSeconds(300));
    assertThat(stale).extracting(b -> b.id().value()).containsExactly("b_old");
  }

  @Test
  void roundTripsVoicemailProvisioning() {
    Bot bot = Bot.create(BotId.of("b_vm"), ownerId, "Ana", "Friendly", T0);
    bot.setCapabilities(List.of(Bot.CAPABILITY_VOICE_CALLS), T0);
    bot.attachWhatsappPhoneNumber("PNID_VM", "+34600000000", T0);
    bot.configureVoiceCalls(new com.expressai.domain.valuetype.VoiceCallSettings(
        true, "Ana", null, java.util.Set.of(), java.time.LocalTime.of(9, 0),
        java.time.LocalTime.of(18, 0)), T0);
    bot.completeVoicemail("2099661450928225", T0.plusSeconds(30));
    bots.save(bot);

    Bot reloaded = bots.findById(BotId.of("b_vm")).orElseThrow();
    assertThat(reloaded.voicemail()).isEqualTo(bot.voicemail());
    assertThat(reloaded.voicemail().status())
        .isEqualTo(com.expressai.domain.enums.VoicemailStatus.READY);
    assertThat(reloaded.voicemail().mediaId()).isEqualTo("2099661450928225");
    assertThat(reloaded.voicemail().phoneNumberId()).isEqualTo("PNID_VM");

    Bot never = Bot.create(BotId.of("b_vm_none"), ownerId, "Ana", "Friendly", T0);
    bots.save(never);
    assertThat(bots.findById(BotId.of("b_vm_none")).orElseThrow().voicemail())
        .isEqualTo(com.expressai.domain.valuetype.VoicemailProvisioning.NONE);
  }

  @Test
  void findsStaleVoiceLineRequestsAwaitingARunOldestFirst() {
    Bot old = voiceEnabled("b_vm_old", T0);
    Bot fresh = voiceEnabled("b_vm_fresh", T0.plusSeconds(600));
    Bot done = voiceEnabled("b_vm_done", T0);
    done.completeVoicemail("m", T0.plusSeconds(10));
    // A turn-off request (V124) is picked up by the same tick.
    Bot turningOff = voiceEnabled("b_vm_off", T0);
    turningOff.completeVoicemail("m", T0.plusSeconds(10));
    turningOff.configureVoiceCalls(new com.expressai.domain.valuetype.VoiceCallSettings(
        false, "V", null, java.util.Set.of(), java.time.LocalTime.of(9, 0),
        java.time.LocalTime.of(18, 0)), T0.plusSeconds(20));
    bots.save(old);
    bots.save(fresh);
    bots.save(done);
    bots.save(turningOff);

    List<Bot> stale = bots.findVoicemailAwaitingRunBefore(T0.plusSeconds(300));
    assertThat(stale).extracting(b -> b.id().value()).containsExactly("b_vm_old", "b_vm_off");
    Bot reloaded = bots.findById(BotId.of("b_vm_off")).orElseThrow();
    assertThat(reloaded.voicemail()).isEqualTo(turningOff.voicemail());
  }

  @Test
  void savesInstagramTokenEncryptedAndLoadsItBack() {
    Bot bot = Bot.create(BotId.of("b_ig_enc"), ownerId, "InstaBot", "p", T0);
    String rawToken = "IGQVJydzE0WVZADWjZAUQ09h";
    bot.connectInstagram("ig_user_1", "instabot_handle", rawToken, T0.plusSeconds(3600), T0);
    bots.save(bot);
    entityManager.flush();

    String rawDbValue = (String) entityManager.getEntityManager()
        .createNativeQuery("select instagram_access_token from bots where id = :id")
        .setParameter("id", "b_ig_enc")
        .getSingleResult();

    assertThat(rawDbValue).startsWith("v1:").isNotEqualTo(rawToken);

    entityManager.clear();
    Bot reloaded = bots.findById(BotId.of("b_ig_enc")).orElseThrow();
    assertThat(reloaded.instagramAccessToken()).contains(rawToken);
  }

  @Test
  void loadsLegacyPlainInstagramToken() {
    Bot bot = Bot.create(BotId.of("b_ig_plain"), ownerId, "PlainInsta", "p", T0);
    bots.save(bot);
    entityManager.flush();

    String plainToken = "IGPLAIN_LEGACY_TOKEN_123";
    entityManager.getEntityManager()
        .createNativeQuery("update bots set instagram_user_id = 'ig_legacy', instagram_access_token = :token where id = :id")
        .setParameter("token", plainToken)
        .setParameter("id", "b_ig_plain")
        .executeUpdate();
    entityManager.clear();

    Bot reloaded = bots.findById(BotId.of("b_ig_plain")).orElseThrow();
    assertThat(reloaded.instagramAccessToken()).contains(plainToken);
  }

  private Bot voiceEnabled(String id, Instant requestedAt) {
    Bot bot = Bot.create(BotId.of(id), ownerId, "V", "p", T0);
    bot.setCapabilities(List.of(Bot.CAPABILITY_VOICE_CALLS), T0);
    bot.attachWhatsappPhoneNumber("PNID_" + id, "+34600000000", T0);
    bot.configureVoiceCalls(new com.expressai.domain.valuetype.VoiceCallSettings(
        true, "V", null, java.util.Set.of(), java.time.LocalTime.of(9, 0),
        java.time.LocalTime.of(18, 0)), requestedAt);
    return bot;
  }

  @Test
  void previewCannotOverwriteTheLiveBot() {
    Bot live = Bot.create(BotId.of("b_preview_" + System.nanoTime()), ownerId, "B", "live", T0);
    bots.save(live);
    Bot preview = live.previewCopy();
    preview.changePersonality("draft", T0);
    org.assertj.core.api.Assertions.assertThatThrownBy(() -> bots.save(preview))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test void migrationDoesNotRestoreDisconnectedChannelOrOldReplyMode() {
    var bot = Bot.create(BotId.of("migration"), ownerId, "B", "p", T0);
    bot.attachWhatsappPhoneNumber("pn-migration", null, T0);
    bot.linkAdminPhone("34555", T0);
    bots.save(bot);
    var snapshot = bots.findById(bot.id()).orElseThrow();
    bot.disconnectWhatsapp(T0.plusSeconds(1));
    bot.changeReplyMode(ReplyMode.SELF_ONLY, T0.plusSeconds(1));
    bots.save(bot);
    bots.clearAdminPhone(snapshot);
    var current = bots.findById(bot.id()).orElseThrow();
    assertThat(current.whatsappPhoneNumberId()).isEmpty();
    assertThat(current.replyMode()).isEqualTo(ReplyMode.SELF_ONLY);
    assertThat(current.adminPhone()).isEmpty();
    current.linkAdminPhone("34666", T0.plusSeconds(2));
    bots.save(current);
    bots.clearAdminPhone(snapshot);
    assertThat(bots.findById(bot.id()).orElseThrow().adminPhone()).contains("34666");
  }
}
