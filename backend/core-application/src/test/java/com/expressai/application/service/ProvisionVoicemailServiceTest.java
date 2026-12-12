package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.SpeechSynthesisGateway;
import com.expressai.application.port.out.SpeechSynthesisGateway.SynthesizedSpeech;
import com.expressai.application.port.out.VoicemailProvisioningException;
import com.expressai.application.port.out.WhatsappCallingGateway;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.enums.VoicemailStatus;
import com.expressai.domain.exception.BotOwnershipException;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.VoiceCallSettings;
import com.expressai.domain.valuetype.VoicemailProvisioning;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ProvisionVoicemailServiceTest {

  private static final Instant NOW = Instant.parse("2026-09-05T10:00:00Z");
  private static final UserId OWNER = UserId.of("u-1");
  private static final BotId BOT_ID = BotId.of("b-1");
  private static final byte[] OGG = {'O', 'g', 'g', 'S'};

  @Mock private BotRepository bots;
  @Mock private SpeechSynthesisGateway speech;
  @Mock private WhatsappCallingGateway calling;
  @Mock private Clock clock;

  private final List<Runnable> submitted = new ArrayList<>();
  private final Executor executor = submitted::add;
  private ProvisionVoicemailService service;
  private Bot bot;

  @BeforeEach
  void setUp() {
    service = new ProvisionVoicemailService(bots, speech, calling, clock, executor);
    bot = Bot.create(BOT_ID, OWNER, "Bay Physio", "p", NOW.minusSeconds(3600));
    bot.setCapabilities(List.of(Bot.CAPABILITY_VOICE_CALLS), NOW.minusSeconds(3600));
    bot.setLanguage("en", NOW.minusSeconds(3600));
    bot.attachWhatsappPhoneNumber("PNID_1", "+34600000000", NOW.minusSeconds(3600));
    bot.configureVoiceCalls(new VoiceCallSettings(
        true, "Ana", null, Set.of(), LocalTime.of(9, 0), LocalTime.of(18, 0)), NOW.minusSeconds(60));
  }

  @Test
  void provisionNowSynthesisesUploadsEnablesAndLandsReady() {
    String script = bot.voicemail().script();
    when(clock.now()).thenReturn(NOW);
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));
    when(bots.save(any(Bot.class))).thenAnswer(inv -> inv.getArgument(0));
    when(speech.synthesize(script, "en")).thenReturn(new SynthesizedSpeech(OGG, Duration.ofSeconds(14)));
    when(calling.uploadVoicemailAnnouncement("PNID_1", OGG)).thenReturn("media-42");

    service.provisionNow(BOT_ID);

    InOrder order = inOrder(speech, calling);
    order.verify(speech).synthesize(script, "en");
    order.verify(calling).uploadVoicemailAnnouncement("PNID_1", OGG);
    order.verify(calling).enableVoicemail("PNID_1", "media-42", VoicemailProvisioning.TIMEOUT_SECONDS);
    // The call button goes live only after its voicemail safety net, in the bot's own zone.
    order.verify(calling).enableCalling("PNID_1", "Europe/Madrid");
    assertThat(bot.voicemail().status()).isEqualTo(VoicemailStatus.READY);
    assertThat(bot.voicemail().mediaId()).isEqualTo("media-42");
    assertThat(bot.voicemail().configuredAt()).isEqualTo(NOW);
    verify(bots).save(bot);
  }

  @Test
  void aPendingRowWithoutANumberIsLeftAloneNotFailed() {
    // The domain never opens a request without a number, so this is a hand-edited row; it is
    // logged and skipped — neither a gateway call nor a FAILED write, which the panel would
    // show as an error the owner cannot act on.
    Bot noNumber = Bot.create(BOT_ID, OWNER, "Bay Physio", "p", NOW);
    noNumber.restoreVoicemail(new VoicemailProvisioning(
        VoicemailStatus.PENDING, "Hola", null, null, NOW, null, null));
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(noNumber));

    service.provisionNow(BOT_ID);

    assertThat(noNumber.voicemail().status()).isEqualTo(VoicemailStatus.PENDING);
    verify(bots, never()).save(any());
    verifyNoInteractions(speech, calling);
  }

  @Test
  void provisionsOnTheRowsOwnNumberNotTheBotsCurrentOne() {
    // The request was opened for PNID_1; the bot has since moved to PNID_2 (which opened its
    // own request). This run must not upload to PNID_2 under the old request.
    Bot moved = Bot.create(BOT_ID, OWNER, "Bay Physio", "p", NOW.minusSeconds(3600));
    moved.attachWhatsappPhoneNumber("PNID_2", "+34600000002", NOW);
    moved.restoreVoicemail(VoicemailProvisioning.pending("Hola", "PNID_1", NOW));
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(moved));
    when(speech.synthesize("Hola", "es")).thenReturn(new SynthesizedSpeech(OGG, Duration.ofSeconds(14)));
    when(calling.uploadVoicemailAnnouncement("PNID_1", OGG)).thenReturn("media-1");
    when(bots.save(any(Bot.class))).thenAnswer(inv -> inv.getArgument(0));
    when(clock.now()).thenReturn(NOW);

    service.provisionNow(BOT_ID);

    verify(calling).uploadVoicemailAnnouncement("PNID_1", OGG);
    verify(calling).enableVoicemail("PNID_1", "media-1", VoicemailProvisioning.TIMEOUT_SECONDS);
  }

  @Test
  void aRowResolvedBetweenUploadAndSettingsSkipsTheSettingsPost() {
    // Cheapest guard against a paid pipeline re-running: the row is re-read right before the
    // settings POST, and a row that is no longer this request stops the run there.
    Bot resolved = Bot.create(BOT_ID, OWNER, "Bay Physio", "p", NOW.minusSeconds(3600));
    resolved.attachWhatsappPhoneNumber("PNID_1", "+34600000000", NOW.minusSeconds(3600));
    resolved.restoreVoicemail(bot.voicemail().ready("media-other", NOW));
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot), Optional.of(resolved));
    when(speech.synthesize(anyString(), anyString()))
        .thenReturn(new SynthesizedSpeech(OGG, Duration.ofSeconds(14)));
    when(calling.uploadVoicemailAnnouncement("PNID_1", OGG)).thenReturn("media-42");

    service.provisionNow(BOT_ID);

    verify(calling, never()).enableVoicemail(anyString(), anyString(), anyInt());
    verify(bots, never()).save(any());
  }

  @Test
  void aSaveFailureAfterMetaSucceededDoesNotEscapeOrRewriteTheRow() {
    // Meta is already configured; the only thing lost is our record of it. Logged at ERROR with
    // the media id for an operator; the row is NOT flipped to FAILED (that save would fail the
    // same way) and nothing propagates to the executor thread.
    when(clock.now()).thenReturn(NOW);
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));
    when(speech.synthesize(anyString(), anyString()))
        .thenReturn(new SynthesizedSpeech(OGG, Duration.ofSeconds(14)));
    when(calling.uploadVoicemailAnnouncement("PNID_1", OGG)).thenReturn("media-42");
    when(bots.save(any(Bot.class))).thenThrow(new RuntimeException("connection closed"));

    service.provisionNow(BOT_ID);

    verify(calling).enableVoicemail("PNID_1", "media-42", VoicemailProvisioning.TIMEOUT_SECONDS);
    verify(bots).save(any(Bot.class)); // exactly one attempt
    assertThat(bot.voicemail().status()).isEqualTo(VoicemailStatus.READY);
  }

  @Test
  void aSpeechFailureLandsOnTheRow() {
    when(clock.now()).thenReturn(NOW);
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));
    when(bots.save(any(Bot.class))).thenAnswer(inv -> inv.getArgument(0));
    when(speech.synthesize(anyString(), anyString()))
        .thenThrow(new VoicemailProvisioningException("Speech synthesis failed (HTTP 401)"));

    service.provisionNow(BOT_ID);

    assertThat(bot.voicemail().status()).isEqualTo(VoicemailStatus.FAILED);
    assertThat(bot.voicemail().error()).isEqualTo("Speech synthesis failed (HTTP 401)");
    verifyNoInteractions(calling);
  }

  @Test
  void anAnnouncementAtOrOverSixtySecondsIsNeverUploaded() {
    when(clock.now()).thenReturn(NOW);
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));
    when(bots.save(any(Bot.class))).thenAnswer(inv -> inv.getArgument(0));
    when(speech.synthesize(anyString(), anyString()))
        .thenReturn(new SynthesizedSpeech(OGG, Duration.ofSeconds(61)));

    service.provisionNow(BOT_ID);

    assertThat(bot.voicemail().status()).isEqualTo(VoicemailStatus.FAILED);
    assertThat(bot.voicemail().error()).contains("61").contains("60");
    verifyNoInteractions(calling);
  }

  @Test
  void aMetaFailureLandsItsMessageOnTheRow() {
    when(clock.now()).thenReturn(NOW);
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));
    when(bots.save(any(Bot.class))).thenAnswer(inv -> inv.getArgument(0));
    when(speech.synthesize(anyString(), anyString()))
        .thenReturn(new SynthesizedSpeech(OGG, Duration.ofSeconds(14)));
    when(calling.uploadVoicemailAnnouncement(anyString(), any()))
        .thenThrow(new VoicemailProvisioningException("(#100) Failed to parse the request body parameters"));

    service.provisionNow(BOT_ID);

    assertThat(bot.voicemail().status()).isEqualTo(VoicemailStatus.FAILED);
    assertThat(bot.voicemail().error()).isEqualTo("(#100) Failed to parse the request body parameters");
    verify(calling, never()).enableVoicemail(anyString(), anyString(), anyInt());
  }

  @Test
  void anUnexpectedExceptionAlsoLandsOnTheRow() {
    when(clock.now()).thenReturn(NOW);
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));
    when(bots.save(any(Bot.class))).thenAnswer(inv -> inv.getArgument(0));
    when(speech.synthesize(anyString(), anyString())).thenThrow(new RuntimeException("boom"));

    service.provisionNow(BOT_ID);

    assertThat(bot.voicemail().status()).isEqualTo(VoicemailStatus.FAILED);
    assertThat(bot.voicemail().error()).contains("boom");
  }

  @Test
  void aRowThatIsNoLongerPendingIsSkipped() {
    bot.completeVoicemail("media-1", NOW.minusSeconds(10));
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));

    service.provisionNow(BOT_ID);

    verifyNoInteractions(speech, calling);
    verify(bots, never()).save(any());
  }

  @Test
  void aScriptChangedMidFlightDropsTheResult() {
    // First load: the script being provisioned. Second load (before save): the owner renamed
    // the greeting, and that save queued its own run — this one must not overwrite it.
    Bot renamed = Bot.create(BOT_ID, OWNER, "Bay Physio", "p", NOW.minusSeconds(3600));
    renamed.setCapabilities(List.of(Bot.CAPABILITY_VOICE_CALLS), NOW.minusSeconds(3600));
    renamed.attachWhatsappPhoneNumber("PNID_1", "+34600000000", NOW.minusSeconds(3600));
    renamed.configureVoiceCalls(new VoiceCallSettings(
        true, "Marta", null, Set.of(), LocalTime.of(9, 0), LocalTime.of(18, 0)), NOW);
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot), Optional.of(renamed));
    when(speech.synthesize(anyString(), anyString()))
        .thenReturn(new SynthesizedSpeech(OGG, Duration.ofSeconds(14)));
    when(calling.uploadVoicemailAnnouncement("PNID_1", OGG)).thenReturn("media-42");

    service.provisionNow(BOT_ID);

    verify(calling, never()).enableVoicemail(anyString(), anyString(), anyInt());
    verify(bots, never()).save(any());
    assertThat(renamed.voicemail().isPending()).isTrue();
  }

  @Test
  void reapplyMarksPendingSavesAndSubmits() {
    bot.completeVoicemail("media-1", NOW.minusSeconds(10));
    when(clock.now()).thenReturn(NOW);
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));
    when(bots.save(any(Bot.class))).thenAnswer(inv -> inv.getArgument(0));

    Bot result = service.reapply(OWNER, BOT_ID);

    assertThat(result.voicemail().isPending()).isTrue();
    assertThat(result.voicemail().requestedAt()).isEqualTo(NOW);
    assertThat(submitted).hasSize(1);
  }

  @Test
  void reapplyRefusesNonOwners() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));

    assertThatThrownBy(() -> service.reapply(UserId.of("u-other"), BOT_ID))
        .isInstanceOf(BotOwnershipException.class);
    verify(bots, never()).save(any());
    assertThat(submitted).isEmpty();
  }

  @Test
  void resubmitStaleSubmitsWhatTheRepositoryReturns() {
    when(clock.now()).thenReturn(NOW);
    Bot other = Bot.create(BotId.of("b-2"), OWNER, "Other", "p", NOW);
    when(bots.findVoicemailAwaitingRunBefore(NOW.minus(Duration.ofMinutes(5))))
        .thenReturn(List.of(bot, other));

    int count = service.resubmitStale();

    assertThat(count).isEqualTo(2);
    assertThat(submitted).hasSize(2);
  }

  @Test
  void submitDoesNotQueueABotAlreadyWaiting() {
    service.submit(BOT_ID);
    service.submit(BOT_ID);
    service.submit(BotId.of("b-2"));

    assertThat(submitted).hasSize(2);
  }

  @Test
  void aRejectedSubmitIsSwallowedAndReleasesTheClaim() {
    List<Runnable> accepted = new ArrayList<>();
    boolean[] reject = {true};
    Executor flaky = task -> {
      if (reject[0]) {
        throw new RejectedExecutionException("queue full");
      }
      accepted.add(task);
    };
    ProvisionVoicemailService svc = new ProvisionVoicemailService(bots, speech, calling, clock, flaky);

    svc.submit(BOT_ID);
    reject[0] = false;
    svc.submit(BOT_ID);

    assertThat(accepted).hasSize(1);
  }

  // ── The call button (self-serve voice calls, 2026-10-15) ──────────────────────────────────

  @Test
  void aCallingFailureAfterVoicemailLandsFailedWithMetasMessage() {
    // Voicemail is in place but the button is not: the owner sees why, and Re-apply re-runs it.
    when(clock.now()).thenReturn(NOW);
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));
    when(bots.save(any(Bot.class))).thenAnswer(inv -> inv.getArgument(0));
    when(speech.synthesize(anyString(), anyString()))
        .thenReturn(new SynthesizedSpeech(OGG, Duration.ofSeconds(14)));
    when(calling.uploadVoicemailAnnouncement("PNID_1", OGG)).thenReturn("media-42");
    org.mockito.Mockito.doThrow(
            new VoicemailProvisioningException("Calling API is not available for this number"))
        .when(calling).enableCalling("PNID_1", "Europe/Madrid");

    service.provisionNow(BOT_ID);

    verify(calling).enableVoicemail("PNID_1", "media-42", VoicemailProvisioning.TIMEOUT_SECONDS);
    assertThat(bot.voicemail().status()).isEqualTo(VoicemailStatus.FAILED);
    assertThat(bot.voicemail().error()).isEqualTo("Calling API is not available for this number");
  }

  @Test
  void anOwnerWhoSwitchesOffDuringTheRunNeverGetsTheButtonTurnedOn() {
    Bot switchedOff = Bot.create(BOT_ID, OWNER, "Bay Physio", "p", NOW.minusSeconds(3600));
    switchedOff.attachWhatsappPhoneNumber("PNID_1", "+34600000000", NOW.minusSeconds(3600));
    switchedOff.restoreVoicemail(VoicemailProvisioning.disabling("PNID_1", NOW));
    // read 1: the run starts; read 2: before the voicemail POST; read 3: before the button.
    when(bots.findById(BOT_ID))
        .thenReturn(Optional.of(bot), Optional.of(bot), Optional.of(switchedOff));
    when(speech.synthesize(anyString(), anyString()))
        .thenReturn(new SynthesizedSpeech(OGG, Duration.ofSeconds(14)));
    when(calling.uploadVoicemailAnnouncement("PNID_1", OGG)).thenReturn("media-42");

    service.provisionNow(BOT_ID);

    verify(calling, never()).enableCalling(anyString(), anyString());
    verify(bots, never()).save(any());
  }

  @Test
  void aDisablingRowTurnsTheButtonOffAndReturnsToNone() {
    bot.configureVoiceCalls(new VoiceCallSettings(
        false, "Ana", null, Set.of(), LocalTime.of(9, 0), LocalTime.of(18, 0)), NOW.minusSeconds(30));
    assertThat(bot.voicemail().status()).isEqualTo(VoicemailStatus.DISABLING);
    when(clock.now()).thenReturn(NOW);
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));
    when(bots.save(any(Bot.class))).thenAnswer(inv -> inv.getArgument(0));

    service.provisionNow(BOT_ID);

    verify(calling).disableCalling("PNID_1");
    verifyNoInteractions(speech);
    verify(calling, never()).enableCalling(anyString(), anyString());
    assertThat(bot.voicemail()).isEqualTo(VoicemailProvisioning.NONE);
    verify(bots).save(bot);
  }

  @Test
  void aFailedTurnOffLandsFailedWithMetasMessage() {
    bot.configureVoiceCalls(new VoiceCallSettings(
        false, "Ana", null, Set.of(), LocalTime.of(9, 0), LocalTime.of(18, 0)), NOW.minusSeconds(30));
    when(clock.now()).thenReturn(NOW);
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));
    when(bots.save(any(Bot.class))).thenAnswer(inv -> inv.getArgument(0));
    org.mockito.Mockito.doThrow(new VoicemailProvisioningException("Meta did not respond in time"))
        .when(calling).disableCalling("PNID_1");

    service.provisionNow(BOT_ID);

    assertThat(bot.voicemail().status()).isEqualTo(VoicemailStatus.FAILED);
    assertThat(bot.voicemail().error()).isEqualTo("Meta did not respond in time");
    assertThat(bot.voicemail().phoneNumberId()).isEqualTo("PNID_1");
  }

  @Test
  void aTurnOffSupersededByReEnablingLeavesTheNewRequestAlone() {
    Bot disabling = Bot.create(BOT_ID, OWNER, "Bay Physio", "p", NOW.minusSeconds(3600));
    disabling.attachWhatsappPhoneNumber("PNID_1", "+34600000000", NOW.minusSeconds(3600));
    disabling.restoreVoicemail(VoicemailProvisioning.disabling("PNID_1", NOW.minusSeconds(30)));
    // `bot` is PENDING (re-enabled) by the time the POST returns.
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(disabling), Optional.of(bot));

    service.provisionNow(BOT_ID);

    verify(calling).disableCalling("PNID_1");
    assertThat(bot.voicemail().status()).isEqualTo(VoicemailStatus.PENDING);
    verify(bots, never()).save(any());
  }
}
