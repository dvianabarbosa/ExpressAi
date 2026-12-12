package com.expressai.application.service;

import com.expressai.application.button.ButtonActionPayload;
import com.expressai.application.port.in.SendAppointmentRemindersUseCase;
import com.expressai.application.port.out.AiGateway;
import com.expressai.application.port.out.AiGateway.AiRequest;
import com.expressai.application.port.out.AiGateway.AiResult;
import com.expressai.application.port.out.AppointmentRepository;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.application.port.out.ProcessedMessageStore;
import com.expressai.application.port.out.TemplateButtonActionRepository;
import com.expressai.application.port.out.WhatsappGateway;
import com.expressai.application.spend.SpendAttribution;
import com.expressai.domain.entity.Appointment;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.entity.Message;
import com.expressai.domain.entity.TemplateButtonAction;
import com.expressai.domain.enums.ConversationChannel;
import com.expressai.domain.id.MessageId;
import java.lang.System.Logger;
import java.lang.System.Logger.Level;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.springframework.stereotype.Service;

/** Dispatches pre-appointment reminders ("your delivery / doctor's visit is tomorrow at 10:00").
 *  Sibling to {@link SendOneShotRemindersService} — same tick, same best-effort error handling —
 *  but the row stores the EVENT time and this service derives dueness from the bot's configured
 *  lead, so the owner can change the lead without rewriting rows.
 *
 *  <p>Delivery follows {@link SendDailyRemindersService}'s 24-hour rule: the bot's approved
 *  appointment template when configured (the only thing Meta accepts outside the service window
 *  — the normal case for a reminder sent a day ahead), else free-form AI text when the customer
 *  messaged within 24h, else skip WITHOUT consuming so the reminder retries next tick (it still
 *  goes out if the customer writes in before the appointment). The claim (mark REMINDED) happens
 *  before the send, so a crash drops one reminder rather than double-texting. */
@Service
public final class SendAppointmentRemindersService implements SendAppointmentRemindersUseCase {

  private static final Logger log =
      System.getLogger(SendAppointmentRemindersService.class.getName());

  /** Upper bound of any bot's configurable lead (7 days) — the repository scan horizon. */
  private static final int MAX_LEAD_HOURS = 168;

  private final AppointmentRepository appointments;
  private final ConversationRepository conversations;
  private final BotRepository bots;
  private final WhatsappGateway whatsapp;
  private final AiGateway ai;
  private final TemplateButtonActionRepository buttonActions;
  private final ProcessedMessageStore processedMessages;
  private final Clock clock;
  private final IdGenerator ids;

  public SendAppointmentRemindersService(
      AppointmentRepository appointments,
      ConversationRepository conversations,
      BotRepository bots,
      WhatsappGateway whatsapp,
      AiGateway ai,
      TemplateButtonActionRepository buttonActions,
      ProcessedMessageStore processedMessages,
      Clock clock,
      IdGenerator ids) {
    this.appointments = Objects.requireNonNull(appointments);
    this.conversations = Objects.requireNonNull(conversations);
    this.bots = Objects.requireNonNull(bots);
    this.whatsapp = Objects.requireNonNull(whatsapp);
    this.ai = Objects.requireNonNull(ai);
    this.buttonActions = Objects.requireNonNull(buttonActions);
    this.processedMessages = Objects.requireNonNull(processedMessages, "processedMessages");
    this.clock = Objects.requireNonNull(clock);
    this.ids = Objects.requireNonNull(ids);
  }

  @Override
  public Result run() {
    Instant now = clock.now();
    List<Appointment> candidates =
        appointments.findScheduledWithin(now.plusSeconds(MAX_LEAD_HOURS * 3600L));
    int sent = 0;
    for (Appointment appointment : candidates) {
      Optional<Conversation> convoOpt = conversations.findById(appointment.conversationId());
      if (convoOpt.isEmpty()) continue;
      Conversation convo = convoOpt.get();
      // Appointments are booked in WhatsApp chats only (the tool is off elsewhere) — defensive.
      if (convo.channel() != ConversationChannel.WHATSAPP) continue;
      if (convo.isBotPaused()) continue;
      Optional<Bot> botOpt = bots.findById(appointment.botId());
      if (botOpt.isEmpty()) continue;
      Bot bot = botOpt.get();
      // Defensive: the booking was valid when stored but the owner has since turned the feature
      // off. Not consumed, so re-enabling resumes pending reminders.
      if (!bot.appointmentRemindersEnabled()
          || !bot.hasCapability(Bot.CAPABILITY_APPOINTMENTS)) continue;
      if (bot.whatsappPhoneNumberId().isEmpty()) continue;
      if (now.isBefore(appointment.reminderDueAt(bot.appointmentReminderLeadHours()))) continue;
      if (!appointment.appointmentAt().isAfter(now)) {
        // The event already passed unreminded (downtime backlog): a "your appointment is coming
        // up" message now would be wrong. Consume silently so the row stops rescanning.
        appointment.markReminded(now);
        appointments.save(appointment);
        log.log(Level.INFO, "[appointment] consumed past-due appointment="
            + appointment.id().value() + " without reminding — event time already passed");
        continue;
      }
      boolean hasTemplate = bot.appointmentTemplateName().isPresent()
          && bot.appointmentTemplateLanguage().isPresent();
      if (!hasTemplate && !convo.withinServiceWindow(now)) {
        // Free-form would be rejected by Meta. Not consumed: retried next tick, and delivered
        // free-form if the customer messages in before the appointment.
        log.log(Level.INFO, "[appointment] skip appointment=" + appointment.id().value()
            + " — outside 24h window and no template configured"
            + " (configure a template to reach inactive customers)");
        continue;
      }
      if (deliver(bot, convo, appointment, hasTemplate, now)) {
        sent++;
      }
    }
    return new Result(candidates.size(), sent);
  }

  private boolean deliver(
      Bot bot, Conversation convo, Appointment appointment, boolean viaTemplate, Instant now) {
    ZoneId zone = serviceZone(bot);
    String whenPhrase =
        whenPhrase(appointment.appointmentAt().atZone(zone), now.atZone(zone), bot.language());
    return viaTemplate
        ? deliverViaTemplate(bot, convo, appointment, whenPhrase, now)
        : deliverFreeForm(bot, convo, appointment, whenPhrase, now);
  }

  /** Sends the reminder as the bot's approved appointment template — works regardless of the 24h
   *  window. Params resolve {@link Bot#TEMPLATE_PARAM_CUSTOMER_NAME},
   *  {@link Bot#TEMPLATE_PARAM_APPOINTMENT_SUMMARY} and
   *  {@link Bot#TEMPLATE_PARAM_APPOINTMENT_WHEN}; anything else passes verbatim. */
  private boolean deliverViaTemplate(
      Bot bot, Conversation convo, Appointment appointment, String whenPhrase, Instant now) {
    String templateName = bot.appointmentTemplateName().orElseThrow();
    String language = bot.appointmentTemplateLanguage().orElseThrow();
    String customerName = convo.displayPhone().orElseGet(() -> convo.jid().toE164().value());
    List<String> resolved = bot.appointmentTemplateParams().stream()
        .map(p -> {
          if (Bot.TEMPLATE_PARAM_CUSTOMER_NAME.equals(p)) return customerName;
          if (Bot.TEMPLATE_PARAM_APPOINTMENT_SUMMARY.equals(p)) return appointment.summary();
          if (Bot.TEMPLATE_PARAM_APPOINTMENT_WHEN.equals(p)) return whenPhrase;
          return p;
        })
        .toList();

    // The approved template body lives at Meta; record a readable marker for the panel.
    String marker = resolved.isEmpty()
        ? "[" + templateName + "]"
        : "[" + templateName + "] " + String.join(" · ", resolved);
    Message persisted = convo.appendAssistantMessage(
        MessageId.of(ids.newId()), marker, now, com.expressai.domain.enums.MessageOrigin.BULK);
    conversations.save(convo);

    // Claim BEFORE the send: re-firing on the next tick would double-message the customer when
    // WhatsApp recovers. The assistant turn is persisted either way so the operator sees the
    // attempt.
    appointment.markReminded(now);
    appointments.save(appointment);

    List<TemplateButtonAction> bindings =
        buttonActions.findByBotIdAndTemplateName(bot.id(), templateName);
    List<String> buttonPayloads =
        bindings.isEmpty() ? List.of() : ButtonActionPayload.payloadsFor(bindings);

    String wamid;
    try {
      wamid = whatsapp.sendTemplate(
          bot.whatsappPhoneNumberId().orElseThrow(),
          convo.jid(),
          new WhatsappGateway.TemplateMessage(
              templateName, language, List.of(), resolved, buttonPayloads, null));
    } catch (RuntimeException ex) {
      conversations.markMessageFailed(persisted.id(), failureText(ex));
      log.log(Level.WARNING,
          "[appointment] template send failed convo=" + convo.id().value() + ": " + ex);
      return false;
    }
    if (wamid != null) {
      conversations.attachWabaMessageId(persisted.id(), wamid);
      // Register our own sent wamid so a Coexistence echo of this send is recognised as ours and
      // does not pause the bot (IngestOwnerEchoService dedupes on it). Essential here: the row
      // stores a template marker, not the delivered text, so that service's content-match guard
      // can never recognise this send.
      processedMessages.recordIfAbsent(wamid);
    }
    return true;
  }

  /** Free-form AI reminder in the bot's persona — only valid inside the 24h service window (the
   *  caller checked). The AI turn runs before the claim so an LLM failure leaves the appointment
   *  unconsumed and it retries next tick. */
  private boolean deliverFreeForm(
      Bot bot, Conversation convo, Appointment appointment, String whenPhrase, Instant now) {
    try (var spend = SpendAttribution.forBot(bot.id().value())) {
      return deliverFreeFormUnscoped(bot, convo, appointment, whenPhrase, now);
    }
  }

  private boolean deliverFreeFormUnscoped(
      Bot bot, Conversation convo, Appointment appointment, String whenPhrase, Instant now) {
    String prompt = buildPrompt(appointment.summary(), whenPhrase, bot.language());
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
    String text = result.reply();
    if (text == null || text.isBlank()) return false;

    Message persisted = convo.appendAssistantMessage(
        MessageId.of(ids.newId()), text, now, com.expressai.domain.enums.MessageOrigin.BULK);
    conversations.save(convo);

    appointment.markReminded(now);
    appointments.save(appointment);

    String wamid;
    try {
      wamid = whatsapp.sendText(
          bot.whatsappPhoneNumberId().orElseThrow(), convo.jid(), text);
    } catch (RuntimeException ex) {
      conversations.markMessageFailed(persisted.id(), failureText(ex));
      return false;
    }
    if (wamid != null) {
      conversations.attachWabaMessageId(persisted.id(), wamid);
      // Register our own sent wamid so a Coexistence echo of this send is recognised as ours and
      // does not pause the bot (IngestOwnerEchoService dedupes on it).
      processedMessages.recordIfAbsent(wamid);
    }
    return true;
  }

  private static String buildPrompt(String summary, String whenPhrase, String language) {
    if ("en".equals(language)) {
      return "You are sending a proactive reminder about an appointment the customer booked with "
          + "this business. Write a short message (1–3 sentences) in the bot's persona reminding "
          + "them that it is coming up " + whenPhrase + ". Do not start with a generic greeting "
          + "beyond what fits the persona, and do not invent details beyond the booking below.\n\n"
          + "Booked appointment:\n" + summary;
    }
    return "Vas a enviar un recordatorio proactivo sobre una cita/reserva que el cliente hizo con "
        + "este negocio. Escribe un mensaje corto (1–3 frases) en el tono del bot recordándole "
        + "que es " + whenPhrase + ". No empieces con un saludo genérico que no encaje con la "
        + "personalidad y no inventes detalles más allá de la reserva de abajo.\n\n"
        + "Cita reservada:\n" + summary;
  }

  /** Sentence-ready phrase for when the event is, against the bot clock: "hoy a las 18:00" /
   *  "mañana a las 10:00" / "el lunes 2026-07-20 a las 10:00" (English equivalents). Also fills
   *  the {@link Bot#TEMPLATE_PARAM_APPOINTMENT_WHEN} template slot. */
  static String whenPhrase(ZonedDateTime eventAt, ZonedDateTime localNow, String language) {
    LocalDate eventDay = eventAt.toLocalDate();
    LocalDate today = localNow.toLocalDate();
    String time = String.format(
        java.util.Locale.ROOT, "%02d:%02d", eventAt.getHour(), eventAt.getMinute());
    boolean en = "en".equals(language);
    if (eventDay.equals(today)) {
      return en ? "today at " + time : "hoy a las " + time;
    }
    if (eventDay.equals(today.plusDays(1))) {
      return en ? "tomorrow at " + time : "mañana a las " + time;
    }
    String day = dayName(eventDay.getDayOfWeek(), language);
    return en
        ? "on " + day + " " + eventDay + " at " + time
        : "el " + day + " " + eventDay + " a las " + time;
  }

  private static ZoneId serviceZone(Bot bot) {
    return bot.dailyReminderTimezone()
        .or(bot::operatingHoursTimezone)
        .or(bot::orderCutoffTimezone)
        .map(ZoneId::of)
        .orElse(bot.zone());
  }

  private static String dayName(DayOfWeek day, String language) {
    if ("en".equals(language)) {
      return day.name().charAt(0) + day.name().substring(1).toLowerCase();
    }
    return switch (day) {
      case MONDAY -> "lunes";
      case TUESDAY -> "martes";
      case WEDNESDAY -> "miércoles";
      case THURSDAY -> "jueves";
      case FRIDAY -> "viernes";
      case SATURDAY -> "sábado";
      case SUNDAY -> "domingo";
    };
  }

  private static String failureText(RuntimeException ex) {
    String msg = ex.getMessage();
    if (msg == null || msg.isBlank()) {
      msg = ex.getClass().getSimpleName();
    }
    return msg.length() > 1000 ? msg.substring(0, 1000) : msg;
  }
}
