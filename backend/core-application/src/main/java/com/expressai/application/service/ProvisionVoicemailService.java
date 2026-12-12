package com.expressai.application.service;

import com.expressai.application.port.in.ProvisionVoicemailUseCase;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.SpeechSynthesisGateway;
import com.expressai.application.port.out.SpeechSynthesisGateway.SynthesizedSpeech;
import com.expressai.application.port.out.WhatsappCallingGateway;
import com.expressai.application.spend.SpendAttribution;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.exception.BotNotFoundException;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.VoicemailProvisioning;
import java.lang.System.Logger;
import java.lang.System.Logger.Level;
import java.time.Duration;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

/** Provisions the bot's voice line on Meta off the request thread. Turning it on is TTS, media
 *  upload, the {@code calling.voicemail} POST and then the call button POST (status, SIP, codecs,
 *  hours) — voicemail strictly first, so the button never goes live without its never-silence
 *  safety net. Turning it off (a DISABLING row) is one {@code calling.status DISABLED} POST.
 *  None of these may sit on a settings save. Same shape as {@link
 *  RefreshWebsiteKnowledgeService}, for the same reasons: the executor is the claim (no
 *  PROVISIONING state — a row stays PENDING until a run lands READY or FAILED, and {@link
 *  #resubmitStale} re-queues what a restart left behind); the in-flight set dedups only the
 *  QUEUE, so a run that has started may be queued once more and picks up a greeting the owner
 *  changed mid-run; a rejected submit is swallowed and the stale tick retries it. FAILED is
 *  terminal until the owner re-applies ({@code Bot.syncVoicemailRequest} never re-opens a row for
 *  the same script and number): an automatic retry would loop TTS and Meta spend on a permanent
 *  error (wrong number, revoked WABA) with nobody watching. Every failure path writes the row —
 *  the owner is looking at a status pill. */
@Service
public class ProvisionVoicemailService implements ProvisionVoicemailUseCase {

  private static final Logger log = System.getLogger(ProvisionVoicemailService.class.getName());
  static final Duration STALE_AFTER = Duration.ofMinutes(5);
  /** Meta's hard limit on the announcement file. */
  static final Duration MAX_ANNOUNCEMENT = Duration.ofSeconds(60);

  private final BotRepository bots;
  private final SpeechSynthesisGateway speech;
  private final WhatsappCallingGateway calling;
  private final Clock clock;
  private final Executor executor;
  private final Set<BotId> queued = ConcurrentHashMap.newKeySet();

  public ProvisionVoicemailService(
      BotRepository bots,
      SpeechSynthesisGateway speech,
      WhatsappCallingGateway calling,
      Clock clock,
      @Qualifier("voicemailProvisioningExecutor") Executor executor) {
    this.bots = Objects.requireNonNull(bots, "bots");
    this.speech = Objects.requireNonNull(speech, "speech");
    this.calling = Objects.requireNonNull(calling, "calling");
    this.clock = Objects.requireNonNull(clock, "clock");
    this.executor = Objects.requireNonNull(executor, "executor");
  }

  @Override
  public Bot reapply(UserId requesterId, BotId botId) {
    Bot bot = bots.findById(botId).orElseThrow(() -> new BotNotFoundException(botId));
    bot.assertOwnedBy(requesterId);
    bot.requestVoicemailReapply(clock.now());
    Bot saved = bots.save(bot);
    submit(botId);
    return saved;
  }

  @Override
  public void submit(BotId botId) {
    if (!queued.add(botId)) {
      return; // already waiting in the queue — a double click and the stale tick both land here
    }
    try {
      executor.execute(() -> {
        queued.remove(botId); // the run owns the row from here; a later submit may queue again
        provisionNow(botId);
      });
    } catch (RejectedExecutionException ex) {
      queued.remove(botId);
      log.log(Level.WARNING, "[voicemail] submit rejected for " + botId.value()
          + " (queue full or shutting down); the row stays PENDING for the next tick");
    } catch (RuntimeException ex) {
      queued.remove(botId);
      throw ex;
    }
  }

  @Override
  public int resubmitStale() {
    List<Bot> stale = bots.findVoicemailAwaitingRunBefore(clock.now().minus(STALE_AFTER));
    for (Bot bot : stale) {
      submit(bot.id());
    }
    return stale.size();
  }

  /** The unit of work. Public so the executor lambda and the tests share one path. The request
   *  is the row's own (script, phoneNumberId) — never the bot's current number, which may have
   *  moved on and opened its own request. */
  public void provisionNow(BotId botId) {
    try (var spend = SpendAttribution.forBot(botId.value())) {
      provisionNowUnscoped(botId);
    }
  }

  private void provisionNowUnscoped(BotId botId) {
    Bot bot = bots.findById(botId).orElse(null);
    if (bot == null || !bot.voicemail().isAwaitingRun()) {
      return; // superseded, or already resolved by another submission
    }
    if (bot.voicemail().isDisabling()) {
      turnLineOff(botId, bot.voicemail());
      return;
    }
    VoicemailProvisioning request = bot.voicemail();
    String phoneNumberId = request.phoneNumberId();
    if (phoneNumberId == null) {
      // The domain never opens a request without a number; a hand-edited row is not an error
      // the owner can act on, so it is skipped rather than failed.
      log.log(Level.WARNING, "[voicemail] PENDING row without a phone number id for "
          + botId.value() + "; skipping");
      return;
    }
    String script = request.script();
    String mediaId;
    try {
      SynthesizedSpeech audio = speech.synthesize(script, bot.language());
      if (audio.duration().compareTo(MAX_ANNOUNCEMENT) >= 0) {
        throw new IllegalStateException("Announcement is " + audio.duration().toSeconds()
            + "s; Meta allows under " + MAX_ANNOUNCEMENT.toSeconds() + "s");
      }
      mediaId = calling.uploadVoicemailAnnouncement(phoneNumberId, audio.oggOpus());
      // Re-read right before the paid, visible step: a row resolved or re-opened meanwhile (the
      // owner renamed the greeting, another run landed) must not have Meta switched under it.
      if (!sameRequest(bots.findById(botId).orElse(null), request)) {
        log.log(Level.INFO, "[voicemail] dropping run for " + botId.value()
            + " before settings POST: request changed mid-run (uploaded mediaId=" + mediaId + ")");
        return;
      }
      calling.enableVoicemail(phoneNumberId, mediaId, VoicemailProvisioning.TIMEOUT_SECONDS);
      // The button goes live only after voicemail is in place. Re-checked once more: an owner who
      // switched voice off during the upload must not get a button turned on behind them.
      if (!sameRequest(bots.findById(botId).orElse(null), request)) {
        log.log(Level.INFO, "[voicemail] dropping run for " + botId.value()
            + " before enabling calling: request changed mid-run (voicemail mediaId=" + mediaId
            + " is set on Meta)");
        return;
      }
      calling.enableCalling(phoneNumberId, bot.zone().getId());
    } catch (RuntimeException ex) {
      log.log(Level.WARNING, "[voicemail] provisioning failed for " + botId.value()
          + " (" + phoneNumberId + "): " + ex.getMessage());
      Bot current = bots.findById(botId).orElse(null);
      if (!sameRequest(current, request)) {
        return;
      }
      current.failVoicemail(ex.getMessage(), clock.now());
      bots.save(current);
      return;
    }
    // Meta is configured from here on. Losing the write loses only our record of it, and the
    // stale tick would then re-run the whole paid pipeline every minute — so the failure is
    // logged with the media id for an operator instead of being retried or turned into FAILED
    // (that second save would fail the same way).
    Bot current = bots.findById(botId).orElse(null);
    if (!sameRequest(current, request)) {
      log.log(Level.INFO, "[voicemail] dropping result for " + botId.value()
          + ": request changed mid-run (Meta now plays mediaId=" + mediaId + ")");
      return;
    }
    current.completeVoicemail(mediaId, clock.now());
    try {
      bots.save(current);
    } catch (RuntimeException ex) {
      log.log(Level.ERROR, "[voicemail] Meta voicemail and calling ARE enabled for " + botId.value()
          + " phoneNumberId=" + phoneNumberId + " mediaId=" + mediaId
          + " but the row could not be saved; the row stays PENDING — resolve by hand: "
          + ex.getMessage(), ex);
      return;
    }
    log.log(Level.INFO, "[voicemail] provisioned for " + botId.value()
        + " phoneNumberId=" + phoneNumberId + " mediaId=" + mediaId);
  }

  /** One free, idempotent POST. A failure lands FAILED with Meta's reason, which the owner sees on
   *  the panel; their next disabled save or Re-apply retries it. */
  private void turnLineOff(BotId botId, VoicemailProvisioning request) {
    String phoneNumberId = request.phoneNumberId();
    try {
      calling.disableCalling(phoneNumberId);
    } catch (RuntimeException ex) {
      log.log(Level.WARNING, "[voicemail] turning calling off failed for " + botId.value()
          + " (" + phoneNumberId + "): " + ex.getMessage());
      Bot current = bots.findById(botId).orElse(null);
      if (!sameRequest(current, request)) {
        return;
      }
      current.failVoicemail(ex.getMessage(), clock.now());
      bots.save(current);
      return;
    }
    Bot current = bots.findById(botId).orElse(null);
    if (!sameRequest(current, request)) {
      // The owner switched voice back on meanwhile; their PENDING request turns the button on
      // again when it runs.
      log.log(Level.INFO, "[voicemail] calling turned off for " + botId.value()
          + " but the request changed mid-run; leaving the new request alone");
      return;
    }
    current.completeLineOff(clock.now());
    bots.save(current);
    log.log(Level.INFO, "[voicemail] calling turned off for " + botId.value()
        + " phoneNumberId=" + phoneNumberId);
  }

  private static boolean sameRequest(Bot current, VoicemailProvisioning request) {
    return current != null
        && current.voicemail().isAwaitingRun()
        && current.voicemail().isSameRequestAs(request);
  }
}
