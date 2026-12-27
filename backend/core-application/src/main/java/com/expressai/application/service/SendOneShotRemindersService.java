package com.expressai.application.service;

import com.expressai.application.port.in.SendOneShotRemindersUseCase;
import com.expressai.application.port.out.AiGateway;
import com.expressai.application.port.out.AiGateway.AiRequest;
import com.expressai.application.port.out.AiGateway.AiResult;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.application.port.out.OneShotReminderRepository;
import com.expressai.application.port.out.WhatsappGateway;
import com.expressai.application.port.out.WhatsappGateway.TemplateMessage;
import com.expressai.application.port.out.WhatsappTemplateGateway;
import com.expressai.application.service.support.EmailReplyAlerts;
import com.expressai.application.service.support.OwnerConversationAlerts;
import com.expressai.application.service.support.OwnerThreadDelivery;
import com.expressai.application.spend.SpendAttribution;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.entity.Message;
import com.expressai.domain.entity.OneShotReminder;
import com.expressai.domain.enums.ConversationChannel;
import com.expressai.domain.enums.MessageOrigin;
import com.expressai.domain.exception.WhatsappSendException;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.MessageId;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;

/** Dispatches due one-shot reminders. Sibling to {@link SendDailyRemindersService} — same
 *  prompt-shape conventions and best-effort error handling. Outside the WhatsApp service window
 *  an owner reminder stays pending until an approved template or free-form delivery is available.
 *
 *  <p>Skips CUSTOMER reminders whose bot has the reminder feature disabled (defensive — the schedule
 *  was valid when stored but the owner has since turned it off; an OWNER's reminder is not that
 *  automation and ignores the switch) or whose conversation is currently
 *  operator-paused (consistent with the daily-reminder behaviour). A skipped reminder is NOT
 *  marked fired so it'll be retried next tick — that's intentional for the paused case (the
 *  operator may resume), and harmless for the disabled-feature case (it just keeps trying). */
@Service
public final class SendOneShotRemindersService implements SendOneShotRemindersUseCase {

  private static final Logger log = Logger.getLogger(SendOneShotRemindersService.class.getName());
  private static final Pattern META_CODE = Pattern.compile("\"code\"\\s*:\\s*(\\d+)");

  private final OwnerThreadDelivery delivery;
  private final OneShotReminderRepository reminders;
  private final ConversationRepository conversations;
  private final BotRepository bots;
  private final WhatsappGateway whatsapp;
  private final WhatsappTemplateGateway templates;
  // Only for log suppression across ticks (last logged reason per bot). Approval is always
  // checked afresh on the next run.
  private final Map<BotId, String> loggedHolds = new ConcurrentHashMap<>();
  private final AiGateway ai;
  private final Clock clock;
  private final IdGenerator ids;

  public SendOneShotRemindersService(
      OneShotReminderRepository reminders,
      ConversationRepository conversations,
      BotRepository bots,
      WhatsappGateway whatsapp,
      WhatsappTemplateGateway templates,
      AiGateway ai,
      Clock clock,
      IdGenerator ids, OwnerThreadDelivery delivery) {
    this.delivery = delivery;
    this.reminders = Objects.requireNonNull(reminders);
    this.conversations = Objects.requireNonNull(conversations);
    this.bots = Objects.requireNonNull(bots);
    this.whatsapp = Objects.requireNonNull(whatsapp);
    this.templates = Objects.requireNonNull(templates);
    this.ai = Objects.requireNonNull(ai);
    this.clock = Objects.requireNonNull(clock);
    this.ids = Objects.requireNonNull(ids);
  }

  @Override
  public Result run() {
    Instant now = clock.now();
    List<OneShotReminder> due = reminders.findDue(now);
    Map<BotId, Optional<String>> approvedLanguages = new HashMap<>();
    int sent = 0;
    for (OneShotReminder reminder : due) {
      try {
        Optional<Conversation> convoOpt = conversations.findById(reminder.conversationId());
        if (convoOpt.isEmpty()) continue;
        Conversation convo = convoOpt.get();
        if (convo.isBotPaused()) continue;
        Optional<Bot> botOpt = bots.findById(convo.botId());
        if (botOpt.isEmpty()) continue;
        Bot bot = botOpt.get();
        // dailyReminderEnabled governs the CUSTOMER reminder automation. The owner's own reminder
        // was scheduled with that gate waived (ScheduleReminderService), so it must be waived here
        // too — otherwise the row is stored, skipped every tick and never arrives (prod, 2026-09-02).
        if (!reminder.forOwner() && !bot.dailyReminderEnabled()) continue;
        // The dashboard owner thread needs no number.
        if (reminder.forOwner() && !convo.isOwnerAdmin()) continue;
        if (!reminder.forOwner() && (convo.channel() != ConversationChannel.WHATSAPP
            || bot.whatsappPhoneNumberId().isEmpty()
            || (convo.isOwnerAdmin() && delivery.lines().bound(bot, convo)))) continue;
        var target = reminder.forOwner() ? delivery.lines().notificationTarget(bot, convo)
            : Optional.of(convo);
        if (target.isEmpty()) continue;
        // Menu-dish reminders are revalidated against the LIVE menu here: if the owner moved the
        // dish to another day (or dropped it) after scheduling, we reschedule/cancel instead of
        // firing stale content. readyToFire returns false in that case so we skip this tick.
        if (!readyToFire(bot, reminder, now)) continue;
        if (deliver(bot, target.get(), reminder, now, approvedLanguages)) {
          sent++;
        }
      } catch (RuntimeException ex) {
        StackTraceElement[] trace = ex.getStackTrace();
        log.warning("[one-shot] processing failed reminder=" + reminder.id().value()
            + " error=" + ex.getClass().getSimpleName()
            + " at=" + (trace.length == 0 ? "unknown" : trace[0]));
      }
    }
    loggedHolds.keySet().retainAll(approvedLanguages.keySet());
    return new Result(due.size(), sent);
  }

  /** For a menu-dish reminder, confirms the dish is still served on the reminder's day. If the
   *  menu changed, reschedules the reminder to the dish's next serving day (keeping the time of
   *  day) or deletes it when the dish is no longer on the menu at all — then returns false so this
   *  tick doesn't fire it. Reminders not bound to a dish always return true. */
  private boolean readyToFire(Bot bot, OneShotReminder reminder, Instant now) {
    Optional<String> dishOpt = reminder.menuDish();
    if (dishOpt.isEmpty()) {
      return true;
    }
    String dish = dishOpt.get();
    ZoneId zone = bot.dailyReminderTimezone().map(ZoneId::of).orElse(bot.zone());
    ZonedDateTime localFire = reminder.fireAt().atZone(zone);
    boolean servedOnFireDay = bot.dailyReminderValueFor(localFire.toLocalDate())
        .filter(v -> v.equalsIgnoreCase(dish))
        .isPresent();
    if (servedOnFireDay) {
      return true;
    }

    LocalTime fireTime = localFire.toLocalTime();
    LocalDate today = now.atZone(zone).toLocalDate();
    Instant todayFireAt = today.atTime(fireTime).atZone(zone).toInstant();
    LocalDate from = todayFireAt.isAfter(now) ? today : today.plusDays(1);
    Optional<LocalDate> nextDate = bot.nextValueDateFor(dish, from, 30);
    if (nextDate.isPresent()) {
      reminder.reschedule(nextDate.get().atTime(fireTime).atZone(zone).toInstant());
      reminders.save(reminder);
      log.log(Level.INFO, "[one-shot] rescheduled reminder=" + reminder.id().value()
          + " dish=\"" + dish + "\" moved to " + nextDate.get());
    } else {
      reminders.delete(reminder.id());
      log.log(Level.INFO, "[one-shot] cancelled reminder=" + reminder.id().value()
          + " — dish \"" + dish + "\" no longer on the weekly menu");
    }
    return false;
  }

  private Optional<String> approvedLanguage(Bot bot, Conversation convo, OneShotReminder reminder) {
    String reason = "missing WABA";
    Optional<String> wabaId = delivery.lines().waba(bot, convo);
    if (wabaId.isPresent()) {
      String language = EmailReplyAlerts.isEnglish(bot) ? "en" : "es";
      try {
        boolean approved = templates.listTemplates(wabaId.get()).stream()
            .anyMatch(t -> OwnerConversationAlerts.REMINDER_TEMPLATE_NAME.equals(t.name())
                && OwnerThreadDelivery.fits(convo, t, 1)
                && language.equals(t.language()) && "APPROVED".equals(t.status()));
        if (approved) {
          loggedHolds.remove(bot.id());
          return Optional.of(language);
        }
        reason = "no approved owner_reminder in " + language;
      } catch (RuntimeException ex) {
        reason = "template lookup failed " + ex.getClass().getSimpleName();
      }
    }
    if (!reason.equals(loggedHolds.put(bot.id(), reason))) {
      log.warning("[one-shot] holding owner reminders bot=" + bot.id().value()
          + " reminder=" + reminder.id().value() + " " + reason);
    }
    return Optional.empty();
  }

  private boolean deliver(Bot bot, Conversation convo, OneShotReminder reminder, Instant now,
      Map<BotId, Optional<String>> approvedLanguages) {
    TemplateMessage template = null;
    if (reminder.forOwner() && (convo.isManager() || convo.channel() == ConversationChannel.WHATSAPP)
        && !delivery.reachable(bot, convo, now)) {
      Optional<String> language =
          convo.isManager() ? approvedLanguage(bot, convo, reminder)
              : approvedLanguages.computeIfAbsent(bot.id(), ignored -> approvedLanguage(bot, convo, reminder));
      if (language.isEmpty()) {
        return false;
      }
      // Removing controls in snippet can bring separate runs of spaces back together.
      String note = OwnerConversationAlerts.snippet(reminder.instruction())
          .replaceAll("(?U)\\s+", " ").trim();
      template = new TemplateMessage(OwnerConversationAlerts.REMINDER_TEMPLATE_NAME, language.get(),
          List.of(), List.of(note.isEmpty() ? "…" : note));
    }
    try (var spend = SpendAttribution.forBot(bot.id().value())) {
      return deliverUnscoped(bot, convo, reminder, now, template);
    }
  }

  private boolean deliverUnscoped(Bot bot, Conversation convo, OneShotReminder reminder,
      Instant now, TemplateMessage template) {
    String text;
    if (reminder.forOwner()) {
      // The owner's own reminder, delivered word for word. Two reasons not to run it through the
      // model: bot.personality() is the CUSTOMER persona, which must never reach an owner thread
      // (spec 2026-08-29-owner-admin-agent), and an owner who wrote "llamar a la clínica a las
      // 10" wants that back — not a rephrasing of it, and certainly not an embellishment.
      // Keep the full note on the thread even when the template parameter had to be shortened.
      text = "⏰ " + reminder.instruction();
    } else {
      ZoneId zone = bot.dailyReminderTimezone().map(ZoneId::of).orElse(bot.zone());
      ZonedDateTime localNow = now.atZone(zone);
      String prompt = buildPrompt(reminder.instruction(), localNow, bot.language());

      AiResult result;
      try {
        result = ai.processMessage(new AiRequest(
            bot.personality(),
            List.of(),
            prompt,
            List.of(),
            List.of(),
            false,
            false,
            null));
      } catch (RuntimeException ex) {
        return false;
      }
      text = result.reply();
      if (text == null || text.isBlank()) return false;
    }

    // Owner threads: a proactive post. Customer threads: a bulk send, counted apart from replies.
    Message persisted = convo.appendAssistantMessage(MessageId.of(ids.newId()), text, now,
        reminder.forOwner() ? MessageOrigin.PROACTIVE : MessageOrigin.BULK);
    if (reminder.forOwner()) conversations.saveOwnerPost(convo);
    else conversations.save(convo);

    // Mark fired BEFORE attempting the send. If the send fails, we still consume the schedule —
    // re-firing on the next tick would double-message the customer when WhatsApp recovers. The
    // assistant turn is persisted either way so the operator can see we attempted.
    reminder.markFired(now);
    reminders.save(reminder);

    String wamid;
    try {
      wamid = reminder.forOwner()
          ? delivery.send(bot, convo, text, template)
          : whatsapp.sendText(bot.whatsappPhoneNumberId().orElseThrow(), convo.jid(), text);
    } catch (RuntimeException ex) {
      // A provider error can echo the payload, so only the class name and numeric codes are kept.
      String error = ex.getClass().getSimpleName();
      if (ex instanceof WhatsappSendException send) {
        if (send.httpStatus() > 0) {
          error += " status=" + send.httpStatus();
        }
        if (send.metaCode() != null) {
          error += " code=" + send.metaCode();
        }
      } else {
        Matcher code = META_CODE.matcher(Objects.toString(ex.getMessage(), ""));
        if (code.find()) {
          error += " code=" + code.group(1);
        }
      }
      log.warning("[one-shot] send failed reminder=" + reminder.id().value()
          + " bot=" + bot.id().value() + " error=" + error);
      conversations.markMessageFailed(persisted.id(), error);
      return false;
    }
    if (wamid != null) {
      conversations.attachWabaMessageId(persisted.id(), wamid);
    }
    return true;
  }

  /** Minimal frame: the LLM writes a short follow-up message in the bot's persona, grounded by
   *  the stored {@code instruction}. The current local time is included so the model can phrase
   *  the message appropriately ("as you asked, here's your 4:30 PM reminder"). */
  private static String buildPrompt(String instruction, ZonedDateTime localNow, String language) {
    String hhmm = String.format(
        java.util.Locale.ROOT, "%02d:%02d", localNow.getHour(), localNow.getMinute());
    if ("en".equals(language)) {
      return "You are sending a one-time reminder that the customer asked for earlier. Write a "
          + "short message (1–3 sentences) in the bot's persona. Do not start with a generic "
          + "greeting beyond what fits the persona — the customer expects this message at this "
          + "time. Current local time: " + hhmm + ".\n\n"
          + "Reminder context (what the customer wanted to be reminded about):\n"
          + instruction;
    }
    return "Vas a enviar un recordatorio puntual que el cliente pidió antes. Escribe un mensaje "
        + "corto (1–3 frases) en el tono del bot. No empieces con un saludo genérico que no "
        + "encaje con la personalidad — el cliente espera este mensaje a esta hora. Hora local "
        + "actual: " + hhmm + ".\n\n"
        + "Contexto del recordatorio (lo que el cliente quería que le recordaran):\n"
        + instruction;
  }
}
