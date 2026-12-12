package com.expressai.application.service;

import com.expressai.application.port.in.ConfigureVoiceCallsUseCase;
import com.expressai.application.port.in.ProvisionVoicemailUseCase;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.exception.BotNotFoundException;
import java.util.Objects;
import org.springframework.stereotype.Service;

@Service
public final class ConfigureVoiceCallsService implements ConfigureVoiceCallsUseCase {

  private final BotRepository bots;
  private final Clock clock;
  private final ProvisionVoicemailUseCase provisionVoicemail;

  public ConfigureVoiceCallsService(
      BotRepository bots, Clock clock, ProvisionVoicemailUseCase provisionVoicemail) {
    this.bots = Objects.requireNonNull(bots);
    this.clock = Objects.requireNonNull(clock);
    this.provisionVoicemail = Objects.requireNonNull(provisionVoicemail);
  }

  @Override
  public Bot configure(Command command) {
    Bot bot = bots.findById(command.botId())
        .orElseThrow(() -> new BotNotFoundException(command.botId()));
    bot.assertOwnedBy(command.requesterId());
    // Bot.configureVoiceCalls enforces CAPABILITY_VOICE_CALLS itself, so a bot that isn't
    // provisioned for voice never gets its settings saved — the invariant (enabled ⟹ has
    // capability) holds even if a stale UI somehow posts this request.
    bot.configureVoiceCalls(command.settings(), clock.now());
    Bot saved = bots.save(bot);
    // The domain decided whether the voice line needs turning on (PENDING) or off (DISABLING);
    // this only queues the run, after the row is saved so the executor reads it when it starts.
    if (saved.voicemail().isAwaitingRun()) {
      provisionVoicemail.submit(saved.id());
    }
    return saved;
  }
}
