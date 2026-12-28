package com.expressai.external.whatsapp;

import com.expressai.application.service.support.ManagerNumber;
import com.expressai.application.port.in.ProvisionVoicemailUseCase;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.WabaPhoneRegistrationGateway;
import com.expressai.application.port.out.WabaPhoneRegistrationGateway.RegistrationResult;
import com.expressai.domain.entity.Bot;
import java.security.SecureRandom;
import java.util.List;
import java.util.concurrent.Executors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * Auto-registers WABA phone numbers with the Cloud API for any bot that has a phone number ID
 * but no recorded register PIN. Generates a random 6-digit PIN per bot, calls Meta, and on
 * success persists the PIN on the bot row so future restarts are no-ops (the {@code WHERE}
 * clause stops matching once a bot is registered).
 *
 * <p>Runs in a background thread on startup so Tomcat traffic isn't held back. Failures are
 * logged and the runner moves on — one bot's bad state shouldn't block the others.
 */
@Component
public class BotWhatsappRegistrationRunner implements ApplicationRunner {

  private static final Logger log = LoggerFactory.getLogger(BotWhatsappRegistrationRunner.class);
  private static final SecureRandom RNG = new SecureRandom();

  private final ManagerNumber manager;
  private final BotRepository bots;
  private final WabaPhoneRegistrationGateway registration;
  private final Clock clock;
  private final ProvisionVoicemailUseCase provisionVoicemail;

  public BotWhatsappRegistrationRunner(
      BotRepository bots,
      WabaPhoneRegistrationGateway registration,
      Clock clock,
      ProvisionVoicemailUseCase provisionVoicemail, ManagerNumber manager) {
    this.manager = manager;
    this.bots = bots;
    this.registration = registration;
    this.clock = clock;
    this.provisionVoicemail = provisionVoicemail;
  }

  @Override
  public void run(ApplicationArguments args) {
    Executors.newSingleThreadExecutor(r -> {
      Thread t = new Thread(r, "bot-waba-register");
      t.setDaemon(true);
      return t;
    }).submit(this::runRegistrations);
  }

  /** One pass over the candidates. Package-private so the test can run it synchronously. */
  void runRegistrations() {
    try {
      List<Bot> candidates = bots.findUnregisteredWhatsappBots();
      if (candidates.isEmpty()) {
        log.info("[waba-register] no bots need registration");
        return;
      }
      log.info("[waba-register] attempting to register {} bot(s)", candidates.size());
      for (Bot bot : candidates) {
        registerOne(bot);
      }
      log.info("[waba-register] pass done");
    } catch (RuntimeException ex) {
      log.warn("[waba-register] aborted with unexpected error", ex);
    }
  }

  private void registerOne(Bot bot) {
    String pnid = bot.whatsappPhoneNumberId().orElse(null);
    if (pnid == null || manager.listed(pnid) || (manager.matches(pnid) && !manager.sharedWith(bot.id()))) return; // shouldn't happen given the query filter

    String pin = randomPin();
    RegistrationResult result = registration.register(pnid, pin);
    switch (result) {
      case OK -> {
        java.time.Instant now = clock.now();
        bot.assignWhatsappRegisterPin(pin, now);
        // Flip the bot to CONNECTED so it doesn't keep showing up in the runner's WHERE clause
        // and so the UI reflects that the number is live.
        bot.attachWhatsappPhoneNumber(pnid, bot.whatsappNumber().orElse(null), now);
        bots.save(bot);
        // A voice-enabled bot registered here has just had its voicemail request opened (or
        // kept); submitting keeps the stale tick as crash recovery, not the path.
        if (bot.voicemail().isPending()) {
          provisionVoicemail.submit(bot.id());
        }
        log.info(
            "[waba-register] bot {} registered (phone {}); PIN persisted, status=CONNECTED",
            bot.id().value(),
            pnid);
      }
      case PIN_MISMATCH ->
          log.warn(
              "[waba-register] bot {} (phone {}) has an existing 2FA PIN we don't know. "
                  + "Disable 2FA in the WhatsApp Business mobile app, then restart the server "
                  + "to retry.",
              bot.id().value(),
              pnid);
      case NOT_AUTHORIZED ->
          log.warn(
              "[waba-register] bot {} (phone {}) — token cannot register this number. "
                  + "Check WABA_ACCESS_TOKEN belongs to the WhatsApp Business Account that "
                  + "owns this phone number.",
              bot.id().value(),
              pnid);
      case RATE_LIMITED ->
          log.warn("[waba-register] bot {} hit rate limit; will retry on next restart", bot.id().value());
      case UNKNOWN_ERROR ->
          log.warn("[waba-register] bot {} unknown failure; check earlier log lines", bot.id().value());
    }
  }

  private static String randomPin() {
    return String.format("%06d", RNG.nextInt(1_000_000));
  }
}
