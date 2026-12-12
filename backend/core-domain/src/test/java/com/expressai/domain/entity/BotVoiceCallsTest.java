package com.expressai.domain.entity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.expressai.domain.enums.VoicemailStatus;
import com.expressai.domain.exception.CapabilityNotProvisionedException;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.VoiceCallSettings;
import com.expressai.domain.valuetype.VoicemailAnnouncement;
import com.expressai.domain.valuetype.VoicemailProvisioning;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalTime;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class BotVoiceCallsTest {

  private static final BotId BOT_ID = BotId.of("b_1");
  private static final UserId OWNER = UserId.of("u_1");
  private static final Instant NOW = Instant.parse("2026-08-06T09:00:00Z");

  // No BotTestFixtures builder exists in this module; BotTest's own capability-gated tests
  // (see its ReferralCampaign nested class) use Bot.create(...) + setCapabilities(...), so we
  // mirror that here.
  private static Bot newBot() {
    return Bot.create(BOT_ID, OWNER, "Helper", "Be friendly and concise.", NOW);
  }

  private static VoiceCallSettings settings() {
    return new VoiceCallSettings(
        true, "Ana", "+34600111222",
        Set.of(DayOfWeek.MONDAY, DayOfWeek.TUESDAY),
        LocalTime.of(10, 0), LocalTime.of(18, 0));
  }

  @Test
  void configuring_voice_calls_without_the_capability_is_refused() {
    Bot bot = newBot();
    bot.setCapabilities(List.of(), NOW); // a flavor or an operator took it away
    assertThatThrownBy(() -> bot.configureVoiceCalls(settings(), NOW))
        .isInstanceOf(CapabilityNotProvisionedException.class);
  }

  @Test
  void configuring_voice_calls_with_the_capability_stores_the_settings() {
    Bot bot = newBot();
    bot.setCapabilities(List.of(Bot.CAPABILITY_VOICE_CALLS), NOW);
    bot.configureVoiceCalls(settings(), NOW);
    assertThat(bot.voiceCalls()).contains(settings());
    assertThat(bot.updatedAt()).isEqualTo(NOW);
  }

  @Test
  void transfer_is_only_offered_inside_the_configured_window() {
    VoiceCallSettings s = settings();
    // Monday 11:00 Madrid — inside
    assertThat(s.transferAvailableAt(DayOfWeek.MONDAY, LocalTime.of(11, 0))).isTrue();
    // Monday 22:00 — outside the window
    assertThat(s.transferAvailableAt(DayOfWeek.MONDAY, LocalTime.of(22, 0))).isFalse();
    // Sunday 11:00 — not a configured day
    assertThat(s.transferAvailableAt(DayOfWeek.SUNDAY, LocalTime.of(11, 0))).isFalse();
  }

  @Test
  void a_blank_transfer_number_means_transfer_is_never_offered() {
    VoiceCallSettings s = new VoiceCallSettings(
        true, "Ana", "  ", Set.of(DayOfWeek.MONDAY), LocalTime.of(9, 0), LocalTime.of(18, 0));
    assertThat(s.transferAvailableAt(DayOfWeek.MONDAY, LocalTime.of(11, 0))).isFalse();
  }

  // ── Voicemail provisioning (2026-09-05) ─────────────────────────────────────
  // One rule, Bot.syncVoicemailRequest: request PENDING iff voice is enabled AND a number
  // exists AND the row is not already for (script, number) in any status.

  private static Bot voiceBot() {
    Bot bot = newBot();
    bot.setCapabilities(List.of(Bot.CAPABILITY_VOICE_CALLS), NOW);
    return bot;
  }

  private static Bot connectedVoiceBot() {
    Bot bot = voiceBot();
    bot.attachWhatsappPhoneNumber("PNID_1", "+34600000000", NOW);
    return bot;
  }

  private static VoiceCallSettings enabledAs(String greetingName) {
    return new VoiceCallSettings(
        true, greetingName, null, Set.of(), LocalTime.of(9, 0), LocalTime.of(18, 0));
  }

  private static VoiceCallSettings disabled() {
    return new VoiceCallSettings(
        false, "Ana", null, Set.of(), LocalTime.of(9, 0), LocalTime.of(18, 0));
  }

  @Test
  void enabling_voice_calls_on_a_connected_bot_requests_voicemail_with_the_rendered_script() {
    Bot bot = connectedVoiceBot();
    bot.configureVoiceCalls(enabledAs("Ana"), NOW);
    assertThat(bot.voicemail().status()).isEqualTo(VoicemailStatus.PENDING);
    assertThat(bot.voicemail().script())
        .isEqualTo(VoicemailAnnouncement.render("es", "Helper", "Ana"));
    assertThat(bot.voicemail().phoneNumberId()).isEqualTo("PNID_1");
    assertThat(bot.voicemail().requestedAt()).isEqualTo(NOW);
  }

  @Test
  void enabling_voice_calls_without_a_number_requests_nothing() {
    Bot bot = voiceBot();
    bot.configureVoiceCalls(enabledAs("Ana"), NOW);
    assertThat(bot.voicemail()).isEqualTo(VoicemailProvisioning.NONE);
  }

  @Test
  void attaching_the_number_later_makes_the_request() {
    Bot bot = voiceBot();
    bot.configureVoiceCalls(enabledAs("Ana"), NOW);
    bot.attachWhatsappPhoneNumber("PNID_1", "+34600000000", NOW.plusSeconds(10));
    assertThat(bot.voicemail().status()).isEqualTo(VoicemailStatus.PENDING);
    assertThat(bot.voicemail().phoneNumberId()).isEqualTo("PNID_1");
  }

  @Test
  void saving_the_same_settings_on_a_ready_row_keeps_it() {
    Bot bot = connectedVoiceBot();
    bot.configureVoiceCalls(enabledAs("Ana"), NOW);
    bot.completeVoicemail("media-1", NOW);
    bot.configureVoiceCalls(enabledAs("Ana"), NOW.plusSeconds(60));
    assertThat(bot.voicemail().status()).isEqualTo(VoicemailStatus.READY);
    assertThat(bot.voicemail().mediaId()).isEqualTo("media-1");
  }

  @Test
  void saving_the_same_settings_on_a_pending_row_keeps_its_request_time() {
    Bot bot = connectedVoiceBot();
    bot.configureVoiceCalls(enabledAs("Ana"), NOW);
    bot.configureVoiceCalls(enabledAs("Ana"), NOW.plusSeconds(60));
    assertThat(bot.voicemail().status()).isEqualTo(VoicemailStatus.PENDING);
    assertThat(bot.voicemail().requestedAt()).isEqualTo(NOW);
  }

  @Test
  void a_failed_row_for_the_same_request_is_terminal() {
    // Neither a settings save nor a same-number re-attach may re-spend TTS + Meta on a row
    // that already failed for exactly this announcement on exactly this number.
    Bot bot = connectedVoiceBot();
    bot.configureVoiceCalls(enabledAs("Ana"), NOW);
    bot.failVoicemail("Meta said no", NOW);
    bot.configureVoiceCalls(enabledAs("Ana"), NOW.plusSeconds(60));
    bot.attachWhatsappPhoneNumber("PNID_1", "+34600000000", NOW.plusSeconds(70));
    assertThat(bot.voicemail().status()).isEqualTo(VoicemailStatus.FAILED);
    assertThat(bot.voicemail().error()).isEqualTo("Meta said no");
  }

  @Test
  void changing_the_greeting_name_re_requests_even_after_a_failure() {
    Bot bot = connectedVoiceBot();
    bot.configureVoiceCalls(enabledAs("Ana"), NOW);
    bot.failVoicemail("Meta said no", NOW);
    bot.configureVoiceCalls(enabledAs("Marta"), NOW.plusSeconds(60));
    assertThat(bot.voicemail().status()).isEqualTo(VoicemailStatus.PENDING);
    assertThat(bot.voicemail().script()).contains("Soy Marta,");
  }

  @Test
  void renaming_the_bot_re_requests_because_the_script_embeds_the_name() {
    Bot bot = connectedVoiceBot();
    bot.configureVoiceCalls(enabledAs("Ana"), NOW);
    bot.completeVoicemail("media-1", NOW);
    bot.rename("Helper Deluxe", NOW.plusSeconds(60));
    assertThat(bot.voicemail().status()).isEqualTo(VoicemailStatus.PENDING);
    assertThat(bot.voicemail().script()).contains("has llamado a Helper Deluxe.");
  }

  @Test
  void changing_the_language_re_requests_in_the_new_language() {
    Bot bot = connectedVoiceBot();
    bot.configureVoiceCalls(enabledAs("Ana"), NOW);
    bot.completeVoicemail("media-1", NOW);
    bot.setLanguage("en", NOW.plusSeconds(60));
    assertThat(bot.voicemail().status()).isEqualTo(VoicemailStatus.PENDING);
    assertThat(bot.voicemail().script()).startsWith("Hi, you've reached Helper.");
  }

  @Test
  void renaming_a_bot_without_voice_requests_nothing() {
    Bot bot = newBot();
    bot.attachWhatsappPhoneNumber("PNID_1", "+34600000000", NOW);
    bot.rename("Other", NOW);
    bot.setLanguage("en", NOW);
    assertThat(bot.voicemail()).isEqualTo(VoicemailProvisioning.NONE);
  }

  @Test
  void saving_disabled_on_a_line_never_turned_on_requests_nothing() {
    Bot bot = connectedVoiceBot();
    bot.configureVoiceCalls(disabled(), NOW);
    bot.rename("Renamed while off", NOW);
    assertThat(bot.voicemail()).isEqualTo(VoicemailProvisioning.NONE);
  }

  @Test
  void disabling_a_ready_line_requests_the_call_button_off_on_its_own_number() {
    Bot bot = connectedVoiceBot();
    bot.configureVoiceCalls(enabledAs("Ana"), NOW);
    bot.completeVoicemail("media-1", NOW);
    bot.configureVoiceCalls(disabled(), NOW.plusSeconds(60));
    assertThat(bot.voicemail().status()).isEqualTo(VoicemailStatus.DISABLING);
    assertThat(bot.voicemail().phoneNumberId()).isEqualTo("PNID_1");
    assertThat(bot.voicemail().script()).isNull();
    assertThat(bot.voicemail().requestedAt()).isEqualTo(NOW.plusSeconds(60));
  }

  @Test
  void disabling_a_pending_or_failed_line_also_requests_it_off() {
    // An enable that half-ran may have left the button on; turning it off is free.
    Bot pending = connectedVoiceBot();
    pending.configureVoiceCalls(enabledAs("Ana"), NOW);
    pending.configureVoiceCalls(disabled(), NOW.plusSeconds(1));
    assertThat(pending.voicemail().status()).isEqualTo(VoicemailStatus.DISABLING);

    Bot failed = connectedVoiceBot();
    failed.configureVoiceCalls(enabledAs("Ana"), NOW);
    failed.failVoicemail("Meta said no", NOW);
    failed.configureVoiceCalls(disabled(), NOW.plusSeconds(1));
    assertThat(failed.voicemail().status()).isEqualTo(VoicemailStatus.DISABLING);
  }

  @Test
  void saving_disabled_again_keeps_the_turn_off_request_time() {
    Bot bot = connectedVoiceBot();
    bot.configureVoiceCalls(enabledAs("Ana"), NOW);
    bot.completeVoicemail("media-1", NOW);
    bot.configureVoiceCalls(disabled(), NOW.plusSeconds(60));
    bot.configureVoiceCalls(disabled(), NOW.plusSeconds(120));
    assertThat(bot.voicemail().requestedAt()).isEqualTo(NOW.plusSeconds(60));
  }

  @Test
  void a_failed_turn_off_is_retried_by_the_next_disabled_save() {
    Bot bot = connectedVoiceBot();
    bot.configureVoiceCalls(enabledAs("Ana"), NOW);
    bot.completeVoicemail("media-1", NOW);
    bot.configureVoiceCalls(disabled(), NOW.plusSeconds(60));
    bot.failVoicemail("Meta down", NOW.plusSeconds(61));
    bot.configureVoiceCalls(disabled(), NOW.plusSeconds(120));
    assertThat(bot.voicemail().status()).isEqualTo(VoicemailStatus.DISABLING);
    assertThat(bot.voicemail().requestedAt()).isEqualTo(NOW.plusSeconds(120));
  }

  @Test
  void a_completed_turn_off_returns_to_none_and_the_next_enable_starts_fresh() {
    Bot bot = connectedVoiceBot();
    bot.configureVoiceCalls(enabledAs("Ana"), NOW);
    bot.completeVoicemail("media-1", NOW);
    bot.configureVoiceCalls(disabled(), NOW.plusSeconds(60));
    bot.completeLineOff(NOW.plusSeconds(61));
    assertThat(bot.voicemail()).isEqualTo(VoicemailProvisioning.NONE);
    assertThat(bot.updatedAt()).isEqualTo(NOW.plusSeconds(61));

    bot.configureVoiceCalls(enabledAs("Ana"), NOW.plusSeconds(120));
    assertThat(bot.voicemail().status()).isEqualTo(VoicemailStatus.PENDING);
    assertThat(bot.voicemail().script())
        .isEqualTo(VoicemailAnnouncement.render("es", "Helper", "Ana"));
  }

  @Test
  void re_enabling_after_a_failed_turn_off_requests_the_line_again() {
    Bot bot = connectedVoiceBot();
    bot.configureVoiceCalls(enabledAs("Ana"), NOW);
    bot.completeVoicemail("media-1", NOW);
    bot.configureVoiceCalls(disabled(), NOW.plusSeconds(60));
    bot.failVoicemail("Meta down", NOW.plusSeconds(61));
    bot.configureVoiceCalls(enabledAs("Ana"), NOW.plusSeconds(120));
    assertThat(bot.voicemail().status()).isEqualTo(VoicemailStatus.PENDING);
  }

  @Test
  void a_number_change_while_disabled_requests_nothing_new() {
    Bot bot = connectedVoiceBot();
    bot.configureVoiceCalls(enabledAs("Ana"), NOW);
    bot.completeVoicemail("media-1", NOW);
    bot.configureVoiceCalls(disabled(), NOW.plusSeconds(60));
    bot.attachWhatsappPhoneNumber("PNID_2", "+34600000001", NOW.plusSeconds(70));
    assertThat(bot.voicemail().status()).isEqualTo(VoicemailStatus.DISABLING);
    assertThat(bot.voicemail().phoneNumberId()).isEqualTo("PNID_1");
  }

  @Test
  void re_attaching_the_same_number_keeps_a_ready_row() {
    // BotWhatsappRegistrationRunner re-attaches the number a bot already has; that must not
    // throw away a READY announcement and spend another TTS + upload for nothing.
    Bot bot = connectedVoiceBot();
    bot.configureVoiceCalls(enabledAs("Ana"), NOW);
    bot.completeVoicemail("media-1", NOW);
    bot.attachWhatsappPhoneNumber("PNID_1", "+34600000000", NOW.plusSeconds(10));
    assertThat(bot.voicemail().status()).isEqualTo(VoicemailStatus.READY);
    assertThat(bot.voicemail().mediaId()).isEqualTo("media-1");
  }

  @Test
  void attaching_a_different_number_re_requests_even_when_ready() {
    Bot bot = connectedVoiceBot();
    bot.configureVoiceCalls(enabledAs("Ana"), NOW);
    bot.completeVoicemail("media-1", NOW);
    bot.attachWhatsappPhoneNumber("PNID_2", "+34600000001", NOW.plusSeconds(10));
    assertThat(bot.voicemail().status()).isEqualTo(VoicemailStatus.PENDING);
    assertThat(bot.voicemail().phoneNumberId()).isEqualTo("PNID_2");
  }

  @Test
  void attaching_a_number_to_a_bot_without_voice_does_not_request_voicemail() {
    Bot bot = newBot();
    bot.attachWhatsappPhoneNumber("PNID_1", "+34600000000", NOW);
    assertThat(bot.voicemail()).isEqualTo(VoicemailProvisioning.NONE);
  }

  @Test
  void reapply_is_the_only_unconditional_path() {
    Bot bot = connectedVoiceBot();
    bot.configureVoiceCalls(enabledAs("Ana"), NOW);
    bot.failVoicemail("Meta said no", NOW);
    bot.requestVoicemailReapply(NOW.plusSeconds(5));
    assertThat(bot.voicemail().status()).isEqualTo(VoicemailStatus.PENDING);
    assertThat(bot.voicemail().requestedAt()).isEqualTo(NOW.plusSeconds(5));

    bot.completeVoicemail("media-1", NOW.plusSeconds(6));
    bot.requestVoicemailReapply(NOW.plusSeconds(7));
    assertThat(bot.voicemail().status()).isEqualTo(VoicemailStatus.PENDING);
  }

  @Test
  void reapply_requires_the_capability_and_a_number() {
    Bot noCapability = newBot();
    noCapability.setCapabilities(List.of(), NOW);
    assertThatThrownBy(() -> noCapability.requestVoicemailReapply(NOW))
        .isInstanceOf(CapabilityNotProvisionedException.class);
    Bot noNumber = voiceBot();
    noNumber.configureVoiceCalls(enabledAs("Ana"), NOW);
    assertThatThrownBy(() -> noNumber.requestVoicemailReapply(NOW))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("WhatsApp number");
  }

  @Test
  void reapply_without_a_greeting_name_uses_the_bot_name_as_the_assistant() {
    Bot bot = connectedVoiceBot();
    bot.configureVoiceCalls(enabledAs(null), NOW);
    bot.requestVoicemailReapply(NOW);
    assertThat(bot.voicemail().script()).contains("Soy Helper, tu asistente virtual");
  }

  @Test
  void reapply_never_turns_on_a_line_the_owner_has_not_enabled() {
    Bot neverConfigured = connectedVoiceBot();
    neverConfigured.requestVoicemailReapply(NOW);
    assertThat(neverConfigured.voicemail()).isEqualTo(VoicemailProvisioning.NONE);

    Bot switchedOff = connectedVoiceBot();
    switchedOff.configureVoiceCalls(disabled(), NOW);
    switchedOff.requestVoicemailReapply(NOW);
    assertThat(switchedOff.voicemail()).isEqualTo(VoicemailProvisioning.NONE);
  }

  @Test
  void reapply_while_switched_off_retries_the_turn_off() {
    Bot bot = connectedVoiceBot();
    bot.configureVoiceCalls(enabledAs("Ana"), NOW);
    bot.completeVoicemail("media-1", NOW);
    bot.configureVoiceCalls(disabled(), NOW.plusSeconds(60));
    bot.failVoicemail("Meta down", NOW.plusSeconds(61));
    bot.requestVoicemailReapply(NOW.plusSeconds(90));
    assertThat(bot.voicemail().status()).isEqualTo(VoicemailStatus.DISABLING);
    assertThat(bot.voicemail().phoneNumberId()).isEqualTo("PNID_1");
    assertThat(bot.voicemail().requestedAt()).isEqualTo(NOW.plusSeconds(90));
  }

  @Test
  void a_new_bot_is_born_with_the_voice_capability_but_no_line() {
    Bot bot = newBot();
    assertThat(bot.hasCapability(Bot.CAPABILITY_VOICE_CALLS)).isTrue();
    assertThat(bot.voiceCalls()).isEmpty();
    assertThat(bot.voicemail()).isEqualTo(VoicemailProvisioning.NONE);
  }

  @Test
  void complete_and_fail_land_on_the_row_and_touch_updated_at() {
    Bot bot = connectedVoiceBot();
    bot.configureVoiceCalls(enabledAs("Ana"), NOW);
    bot.completeVoicemail("media-9", NOW.plusSeconds(20));
    assertThat(bot.voicemail().mediaId()).isEqualTo("media-9");
    assertThat(bot.updatedAt()).isEqualTo(NOW.plusSeconds(20));
    bot.failVoicemail("later failure", NOW.plusSeconds(30));
    assertThat(bot.voicemail().error()).isEqualTo("later failure");
    assertThat(bot.updatedAt()).isEqualTo(NOW.plusSeconds(30));
  }

  @Test
  void restore_is_verbatim_and_does_not_touch_updated_at() {
    Bot bot = newBot();
    VoicemailProvisioning stored =
        VoicemailProvisioning.pending("Hola", "PNID_1", NOW).ready("m", NOW);
    bot.restoreVoicemail(stored);
    assertThat(bot.voicemail()).isSameAs(stored);
    assertThat(bot.updatedAt()).isEqualTo(NOW);
  }
}
