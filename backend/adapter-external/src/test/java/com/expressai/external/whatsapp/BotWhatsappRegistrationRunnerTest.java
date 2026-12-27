package com.expressai.external.whatsapp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.expressai.application.port.in.ProvisionVoicemailUseCase;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.WabaPhoneRegistrationGateway;
import com.expressai.application.port.out.WabaPhoneRegistrationGateway.RegistrationResult;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.VoiceCallSettings;
import java.time.Instant;
import java.time.LocalTime;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class BotWhatsappRegistrationRunnerTest {

  private static final Instant NOW = Instant.parse("2026-09-05T10:00:00Z");
  private static final BotId BOT_ID = BotId.of("b-1");

  @Mock private BotRepository bots;
  @Mock private WabaPhoneRegistrationGateway registration;
  @Mock private Clock clock;
  @Mock private ProvisionVoicemailUseCase provisionVoicemail;

  private BotWhatsappRegistrationRunner runner;

  @BeforeEach
  void setUp() {
    runner = new BotWhatsappRegistrationRunner(bots, registration, clock, provisionVoicemail, new com.expressai.application.service.support.ManagerNumber("", "", ""));
  }

  /** The runner's candidates have a number but no PIN; voice may or may not be enabled. */
  private static Bot unregistered(boolean voiceEnabled) {
    Bot bot = Bot.create(BOT_ID, UserId.of("u-1"), "Bay Physio", "p", NOW);
    bot.attachWhatsappPhoneNumber("PNID_1", "+34600000000", NOW);
    if (voiceEnabled) {
      bot.setCapabilities(List.of(Bot.CAPABILITY_VOICE_CALLS), NOW);
      bot.configureVoiceCalls(new VoiceCallSettings(
          true, "Ana", null, Set.of(), LocalTime.of(9, 0), LocalTime.of(18, 0)), NOW);
    }
    return bot;
  }

  @Test
  void aRegisteredVoiceEnabledBotHasItsPendingVoicemailSubmittedAfterTheSave() {
    Bot bot = unregistered(true);
    when(bots.findUnregisteredWhatsappBots()).thenReturn(List.of(bot));
    when(registration.register(eq("PNID_1"), anyString())).thenReturn(RegistrationResult.OK);
    when(clock.now()).thenReturn(NOW);

    runner.runRegistrations();

    assertThat(bot.whatsappRegisterPin()).isPresent();
    assertThat(bot.voicemail().isPending()).isTrue();
    verify(bots).save(bot);
    verify(provisionVoicemail).submit(BOT_ID);
  }

  @Test
  void aRegisteredBotWithoutVoiceSubmitsNothing() {
    Bot bot = unregistered(false);
    when(bots.findUnregisteredWhatsappBots()).thenReturn(List.of(bot));
    when(registration.register(eq("PNID_1"), anyString())).thenReturn(RegistrationResult.OK);
    when(clock.now()).thenReturn(NOW);

    runner.runRegistrations();

    verify(bots).save(bot);
    verify(provisionVoicemail, never()).submit(any());
  }

  @Test
  void aFailedRegistrationSavesAndSubmitsNothing() {
    Bot bot = unregistered(true);
    when(bots.findUnregisteredWhatsappBots()).thenReturn(List.of(bot));
    when(registration.register(eq("PNID_1"), anyString()))
        .thenReturn(RegistrationResult.PIN_MISMATCH);

    runner.runRegistrations();

    verify(bots, never()).save(any());
    verify(provisionVoicemail, never()).submit(any());
  }

  @Test void reservedNumberIsSkipped() {
    when(bots.findUnregisteredWhatsappBots()).thenReturn(List.of(unregistered(false)));
    new BotWhatsappRegistrationRunner(bots, registration, clock, provisionVoicemail,
        new com.expressai.application.service.support.ManagerNumber("PNID_1", "34555", ""))
        .runRegistrations();
    verify(registration, never()).register(any(), any());
  }
}
