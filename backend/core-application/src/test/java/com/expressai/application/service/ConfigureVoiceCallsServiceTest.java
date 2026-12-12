package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.expressai.application.port.in.ConfigureVoiceCallsUseCase;
import com.expressai.application.port.in.ProvisionVoicemailUseCase;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.exception.BotNotFoundException;
import com.expressai.domain.exception.BotOwnershipException;
import com.expressai.domain.exception.CapabilityNotProvisionedException;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.VoiceCallSettings;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ConfigureVoiceCallsServiceTest {

  private static final Instant NOW = Instant.parse("2026-08-06T09:00:00Z");
  private static final UserId OWNER = UserId.of("u-1");
  private static final BotId BOT_ID = BotId.of("b-1");

  @Mock private BotRepository bots;
  @Mock private Clock clock;
  @Mock private ProvisionVoicemailUseCase provisionVoicemail;

  private ConfigureVoiceCallsUseCase useCase;

  @BeforeEach
  void setUp() {
    useCase = new ConfigureVoiceCallsService(bots, clock, provisionVoicemail);
  }

  private static VoiceCallSettings settings() {
    return new VoiceCallSettings(
        true, "Ana", "+34600111222",
        Set.of(DayOfWeek.MONDAY, DayOfWeek.TUESDAY),
        LocalTime.of(10, 0), LocalTime.of(18, 0));
  }

  @Test
  void configuresAndSaves() {
    Bot bot = Bot.create(BOT_ID, OWNER, "Bot", "p", NOW);
    bot.setCapabilities(List.of(Bot.CAPABILITY_VOICE_CALLS), NOW);
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));
    when(clock.now()).thenReturn(NOW);
    when(bots.save(any())).thenAnswer(inv -> inv.getArgument(0));

    Bot result = useCase.configure(
        new ConfigureVoiceCallsUseCase.Command(OWNER, BOT_ID, settings()));

    assertThat(result.voiceCalls()).contains(settings());
    verify(bots).save(bot);
  }

  @Test
  void refusesNonOwners() {
    Bot bot = Bot.create(BOT_ID, UserId.of("u-other"), "Bot", "p", NOW);
    bot.setCapabilities(List.of(Bot.CAPABILITY_VOICE_CALLS), NOW);
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));

    assertThatThrownBy(() -> useCase.configure(
            new ConfigureVoiceCallsUseCase.Command(OWNER, BOT_ID, settings())))
        .isInstanceOf(BotOwnershipException.class);
    verify(bots, never()).save(any());
  }

  @Test
  void throwsWhenBotMissing() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> useCase.configure(
            new ConfigureVoiceCallsUseCase.Command(OWNER, BOT_ID, settings())))
        .isInstanceOf(BotNotFoundException.class);
  }

  // Mirrors ManageBotSurveyServiceTest's capability guard: the endpoint must 403 (via the global
  // CapabilityNotProvisionedException -> FORBIDDEN mapping) rather than silently saving settings
  // a bot has no VOICE_CALLS provisioning to act on.
  @Test
  void rejectsBotsWithoutTheVoiceCallsCapability() {
    Bot bot = Bot.create(BOT_ID, OWNER, "Bot", "p", NOW);
    bot.setCapabilities(List.of(), NOW); // a flavor or an operator took it away
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));

    assertThatThrownBy(() -> useCase.configure(
            new ConfigureVoiceCallsUseCase.Command(OWNER, BOT_ID, settings())))
        .isInstanceOf(CapabilityNotProvisionedException.class);
    verify(bots, never()).save(any());
  }

  // ── Voicemail provisioning is a step of enabling (2026-09-05) ─────────────

  @Test
  void enablingSubmitsVoicemailProvisioningAfterTheSave() {
    Bot bot = Bot.create(BOT_ID, OWNER, "Bot", "p", NOW);
    bot.attachWhatsappPhoneNumber("PNID_1", "+34600000000", NOW);
    bot.setCapabilities(List.of(Bot.CAPABILITY_VOICE_CALLS), NOW);
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));
    when(clock.now()).thenReturn(NOW);
    when(bots.save(any())).thenAnswer(inv -> inv.getArgument(0));

    Bot result = useCase.configure(
        new ConfigureVoiceCallsUseCase.Command(OWNER, BOT_ID, settings()));

    assertThat(result.voicemail().isPending()).isTrue();
    verify(provisionVoicemail).submit(BOT_ID);
  }

  @Test
  void disablingALineThatWasNeverOnDoesNotSubmit() {
    Bot bot = Bot.create(BOT_ID, OWNER, "Bot", "p", NOW);
    bot.setCapabilities(List.of(Bot.CAPABILITY_VOICE_CALLS), NOW);
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));
    when(clock.now()).thenReturn(NOW);
    when(bots.save(any())).thenAnswer(inv -> inv.getArgument(0));

    useCase.configure(new ConfigureVoiceCallsUseCase.Command(OWNER, BOT_ID,
        new VoiceCallSettings(false, "Ana", null, Set.of(), LocalTime.of(10, 0), LocalTime.of(18, 0))));

    verify(provisionVoicemail, never()).submit(any());
  }

  @Test
  void disablingALiveLineSubmitsTheTurnOff() {
    Bot bot = Bot.create(BOT_ID, OWNER, "Bot", "p", NOW);
    bot.attachWhatsappPhoneNumber("PNID_1", "+34600000000", NOW);
    bot.configureVoiceCalls(settings(), NOW);
    bot.completeVoicemail("media-1", NOW);
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));
    when(clock.now()).thenReturn(NOW);
    when(bots.save(any())).thenAnswer(inv -> inv.getArgument(0));

    Bot result = useCase.configure(new ConfigureVoiceCallsUseCase.Command(OWNER, BOT_ID,
        new VoiceCallSettings(false, "Ana", null, Set.of(), LocalTime.of(10, 0), LocalTime.of(18, 0))));

    assertThat(result.voicemail().isDisabling()).isTrue();
    verify(provisionVoicemail).submit(BOT_ID);
  }

  @Test
  void aReadyRowForTheSameScriptIsNotResubmitted() {
    Bot bot = Bot.create(BOT_ID, OWNER, "Bot", "p", NOW);
    bot.attachWhatsappPhoneNumber("PNID_1", "+34600000000", NOW);
    bot.setCapabilities(List.of(Bot.CAPABILITY_VOICE_CALLS), NOW);
    bot.configureVoiceCalls(settings(), NOW);
    bot.completeVoicemail("media-1", NOW);
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));
    when(clock.now()).thenReturn(NOW);
    when(bots.save(any())).thenAnswer(inv -> inv.getArgument(0));

    useCase.configure(new ConfigureVoiceCallsUseCase.Command(OWNER, BOT_ID, settings()));

    verify(provisionVoicemail, never()).submit(any());
  }

  @Test
  void enablingWithoutANumberSavesButSubmitsNothing() {
    // The domain opens no request without a number (the panel shows "Not set up yet"); the
    // number attaching later is what opens and submits it.
    Bot bot = Bot.create(BOT_ID, OWNER, "Bot", "p", NOW);
    bot.setCapabilities(List.of(Bot.CAPABILITY_VOICE_CALLS), NOW);
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));
    when(clock.now()).thenReturn(NOW);
    when(bots.save(any())).thenAnswer(inv -> inv.getArgument(0));

    Bot result = useCase.configure(
        new ConfigureVoiceCallsUseCase.Command(OWNER, BOT_ID, settings()));

    assertThat(result.voicemail().status()).isNull();
    verify(bots).save(bot);
    verify(provisionVoicemail, never()).submit(any());
  }
}
