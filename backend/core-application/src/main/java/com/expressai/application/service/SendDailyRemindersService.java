package com.expressai.application.service;

import com.expressai.application.button.ButtonActionPayload;
import com.expressai.application.port.in.RegisterDailyOrderPledgeUseCase;
import com.expressai.application.port.in.SendDailyRemindersUseCase;
import com.expressai.application.port.out.TemplateButtonActionRepository;
import com.expressai.application.spend.SpendAttribution;
import com.expressai.domain.entity.TemplateButtonAction;
import com.expressai.application.port.out.AiGateway;
import com.expressai.application.port.out.AiGateway.AiRequest;
import com.expressai.application.port.out.AiGateway.AiResult;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.application.port.out.DailyValueFeedGateway;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.application.port.out.ProcessedMessageStore;
import com.expressai.application.port.out.WhatsappGateway;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.entity.Message;
import com.expressai.domain.enums.ConversationChannel;
import com.expressai.domain.id.MessageId;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.lang.System.Logger;
import java.lang.System.Logger.Level;
import java.util.List;
import java.util.Objects;
import java.util.function.Supplier;
import org.springframework.stereotype.Service;

/** Pushes a proactive daily reminder to every opted-in customer of every bot whose schedule has
 *  arrived. The scheduler invokes {@link #run()} on a short tick (~15 min) so we can stay
 *  agnostic to which exact minute the tick fires — a bot is "due" when its local time has
 *  passed the configured hour/minute today AND we haven't already sent today (per local day).
 *  This makes the job idempotent under restarts and tolerant of missed ticks.
 *
 *  <p>What each reminder says is up to the bot's owner: the {@code reminderInstruction} field
 *  on {@link Bot} is appended to the LLM prompt verbatim. A delivery bot might use it to push
 *  the daily dish; a workout bot might use it for a tip; a horoscope bot for a zodiac line. */
@Service
public final class SendDailyRemindersService implements SendDailyRemindersUseCase {

  private static final Logger log = System.getLogger(SendDailyRemindersService.class.getName());

  private final BotRepository bots;
  private final ConversationRepository conversations;
  private final WhatsappGateway whatsapp;
  private final AiGateway ai;
  private final Clock clock;
  private final IdGenerator ids;
  private final DailyValueFeedGateway feed;
  private final TemplateButtonActionRepository buttonActions;
  private final TemplateHeaderImageMediaUploader headerImageMedia;
  private final ProcessedMessageStore processedMessages;

  public SendDailyRemindersService(
      BotRepository bots,
      ConversationRepository conversations,
      WhatsappGateway whatsapp,
      AiGateway ai,
      Clock clock,
      IdGenerator ids,
      DailyValueFeedGateway feed,
      TemplateButtonActionRepository buttonActions,
      TemplateHeaderImageMediaUploader headerImageMedia,
      ProcessedMessageStore processedMessages) {
    this.bots = Objects.requireNonNull(bots);
    this.conversations = Objects.requireNonNull(conversations);
    this.whatsapp = Objects.requireNonNull(whatsapp);
    this.ai = Objects.requireNonNull(ai);
    this.clock = Objects.requireNonNull(clock);
    this.ids = Objects.requireNonNull(ids);
    this.feed = Objects.requireNonNull(feed);
    this.buttonActions = Objects.requireNonNull(buttonActions);
    this.headerImageMedia = Objects.requireNonNull(headerImageMedia);
    this.processedMessages = Objects.requireNonNull(processedMessages, "processedMessages");
  }

  @Override
  public Result run() {
    Instant now = clock.now();
    List<Bot> due = bots.findAllWithDailyReminderEnabled();
    int sent = 0;
    for (Bot bot : due) {
      if (VacationOutboundPolicy.suppressed(bot, now)) continue;
      if (bot.whatsappPhoneNumberId().isEmpty()) continue;
      ZoneId zone = bot.dailyReminderTimezone().map(ZoneId::of).orElse(null);
      String instruction = bot.dailyReminderInstruction().orElse(null);
      boolean hasTemplate = bot.dailyReminderTemplateName().isPresent()
          && bot.dailyReminderTemplateLanguage().isPresent();
      if (zone == null) continue;
      // Free-form mode needs an instruction; template mode supplies its own content, so a
      // template-configured reminder runs even without an instruction.
      if (instruction == null && !hasTemplate) continue;

      // Resolve a {{feed}} variable once per bot per run. If it can't be resolved, skip this bot's
      // reminders entirely rather than send a stale/empty value. The weekly values (a per-date
      // override, else the weekday rotation) wins; the feed URL is the fallback for owners who
      // prefer an external source.
      String feedValue = null;
      if (hasTemplate && bot.dailyReminderTemplateParams().contains(Bot.TEMPLATE_PARAM_FEED)) {
        LocalDate valueDay = now.atZone(zone).toLocalDate();
        feedValue = bot.dailyReminderValueFor(valueDay)
            .or(() -> feed.fetchTodayValue(bot.dailyReminderFeedUrl().orElse(null)))
            .orElse(null);
        if (feedValue == null) {
          log.log(Level.INFO, "[daily-reminder] skip bot=" + bot.id().value()
              + " — {{feed}} configured but the feed returned no value");
          continue;
        }
      }

      ZonedDateTime localNow = now.atZone(zone);
      LocalDate localToday = localNow.toLocalDate();
      // Image-header templates: the WhatsApp media upload happens at most once per bot per run,
      // and only when a reminder is actually due (this loop ticks ~every 15 min for every bot).
      Supplier<String> headerImageMediaId = memoize(() -> bot.dailyReminderTemplateName()
          .flatMap(template -> headerImageMedia.uploadFor(
              bot.id(), bot.whatsappPhoneNumberId().orElseThrow(), template))
          .orElse(null));
      for (Conversation convo : conversations.findOptedInForDailyReminder(bot.id())) {
        // Reminders go out via WhatsApp; Instagram threads cannot opt in (the reminder tools are
        // off there) — defensive skip in case one ever ends up flagged.
        if (convo.channel() != ConversationChannel.WHATSAPP) continue;
        if (convo.isBotPaused()) continue;
        // Time is fully customer-driven — no system-wide default. A conversation marked
        // opted-in without a time is an inconsistent state (defensive); skip it.
        Integer hour = convo.dailyReminderHourLocal().orElse(null);
        Integer minute = convo.dailyReminderMinuteLocal().orElse(null);
        if (hour == null || minute == null) continue;
        LocalTime scheduled = LocalTime.of(hour, minute);
        if (localNow.toLocalTime().isBefore(scheduled)) continue;
        if (alreadySentToday(convo, zone, localToday)) continue;
        if (deliverReminder(bot, convo, instruction, feedValue, headerImageMediaId, localNow, now)) {
          sent++;
        }
      }
    }
    return new Result(due.size(), sent);
  }

  /** Caches the first {@code get()} result (including null) — not thread-safe, which is fine for
   *  the single-threaded scheduler tick that uses it. */
  private static <T> Supplier<T> memoize(Supplier<T> delegate) {
    return new Supplier<>() {
      private boolean computed;
      private T value;

      @Override
      public T get() {
        if (!computed) {
          value = delegate.get();
          computed = true;
        }
        return value;
      }
    };
  }

  /** A bounded, human-readable failure reason from a send exception (the message of a Cloud API
   *  error typically includes Meta's status + error body). Capped to keep the stored reason sane. */
  private static String failureText(RuntimeException ex) {
    String msg = ex.getMessage();
    if (msg == null || msg.isBlank()) {
      msg = ex.getClass().getSimpleName();
    }
    return msg.length() > 1000 ? msg.substring(0, 1000) : msg;
  }

  private static boolean alreadySentToday(Conversation convo, ZoneId zone, LocalDate today) {
    return convo.lastDailyReminderAt()
        .map(at -> at.atZone(zone).toLocalDate().equals(today))
        .orElse(false);
  }

  /** Sends the reminder, choosing the channel by the WhatsApp 24-hour rule:
   *  <ol>
   *    <li>If the owner configured an approved <em>template</em> for the reminder, send it — this
   *        is the only thing allowed outside the 24h window.</li>
   *    <li>Else if the customer messaged within the last 24h, send free-form AI text (legacy).</li>
   *    <li>Else skip and log — free-form would be rejected by Meta, and no template is configured.</li>
   *  </ol>
   *  Best-effort: a failed LLM call or send is swallowed (returns false) so one bad customer can't
   *  block the rest. */
  private boolean deliverReminder(
      Bot bot, Conversation convo, String instruction, String feedValue,
      Supplier<String> headerImageMediaId, ZonedDateTime localNow, Instant now) {
    try (var spend = SpendAttribution.forBot(bot.id().value())) {
      return deliverReminderUnscoped(bot, convo, instruction, feedValue, headerImageMediaId,
          localNow, now);
    }
  }

  private boolean deliverReminderUnscoped(
      Bot bot, Conversation convo, String instruction, String feedValue,
      Supplier<String> headerImageMediaId, ZonedDateTime localNow, Instant now) {
    if (bot.dailyReminderTemplateName().isPresent()
        && bot.dailyReminderTemplateLanguage().isPresent()) {
      return deliverViaTemplate(bot, convo, feedValue, headerImageMediaId, now);
    }
    if (!convo.withinServiceWindow(now)) {
      log.log(Level.INFO,
          "[daily-reminder] skip convo=" + convo.id().value()
              + " — outside 24h window and no template configured"
              + " (configure a template to reach inactive customers)");
      return false;
    }
    // When the bot has operating hours, tell the LLM the next day an order can actually be served
    // (today if open & before cutoff, else the next open day) so a reminder on a closed day or
    // past the cutoff points the customer to that day instead of implying same-day availability.
    LocalDate deliverable = bot.operatingHoursEnabled()
        ? BatchServiceDates.accepting(bot, now, localNow.getZone())
        : null;
    String prompt = buildPrompt(instruction, localNow, deliverable, bot.language());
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
    convo.markDailyReminderSent(now);
    conversations.save(convo);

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

  /** Sends the reminder as the configured approved template. Fills the template's variables in
   *  order from {@code dailyReminderTemplateParams}: {@link Bot#TEMPLATE_PARAM_CUSTOMER_NAME} →
   *  per-customer name, {@link Bot#TEMPLATE_PARAM_FEED} → today's value pre-fetched from the feed,
   *  {@link Bot#TEMPLATE_PARAM_NEXT_DAY} → next available delivery/service day, anything else →
   *  verbatim. Works regardless of the 24h window. Domain-neutral. */
  private boolean deliverViaTemplate(
      Bot bot, Conversation convo, String feedValue, Supplier<String> headerImageMediaId,
      Instant now) {
    String templateName = bot.dailyReminderTemplateName().orElseThrow();
    String language = bot.dailyReminderTemplateLanguage().orElseThrow();
    String customerName = convo.displayPhone().orElseGet(() -> convo.jid().toE164().value());
    String nextDay = bot.operatingHoursEnabled() ? nextDeliverableDay(bot, now, language) : "";
    String serviceDay = bot.operatingHoursEnabled() ? serviceDayPhrase(bot, now, language) : "";
    List<String> resolved = bot.dailyReminderTemplateParams().stream()
        .map(p -> {
          if (Bot.TEMPLATE_PARAM_CUSTOMER_NAME.equals(p)) return customerName;
          if (Bot.TEMPLATE_PARAM_FEED.equals(p)) return feedValue;
          if (Bot.TEMPLATE_PARAM_NEXT_DAY.equals(p)) return nextDay;
          if (Bot.TEMPLATE_PARAM_SERVICE_DAY.equals(p)) return serviceDay;
          return p;
        })
        .toList();

    // The approved template body lives at Meta, not here; record a readable marker for the panel.
    String marker = resolved.isEmpty()
        ? "[" + templateName + "]"
        : "[" + templateName + "] " + String.join(" · ", resolved);
    Message persisted = convo.appendAssistantMessage(
        MessageId.of(ids.newId()), marker, now, com.expressai.domain.enums.MessageOrigin.BULK);
    convo.markDailyReminderSent(now);
    conversations.save(convo);

    // Per-button payloads: honour the owner's configured button actions for this template (the same
    // bindings broadcasts use — Pledge N / Unsubscribe / Ask-quantity / AI). This is what lets a
    // customer tap "Cancelar suscripción" and actually opt out instead of being pledged. Only when
    // no bindings exist do we fall back to the legacy positional default (button 0 → 1 ración,
    // button 1 → 2 raciones) so older batch templates keep working untouched.
    List<TemplateButtonAction> bindings =
        buttonActions.findByBotIdAndTemplateName(bot.id(), templateName);
    List<String> buttonPayloads;
    if (!bindings.isEmpty()) {
      buttonPayloads = ButtonActionPayload.payloadsFor(bindings);
    } else if (bot.batchPreorderEnabled()) {
      buttonPayloads = List.of(
          RegisterDailyOrderPledgeUseCase.pledgePayload(1),
          RegisterDailyOrderPledgeUseCase.pledgePayload(2));
    } else {
      buttonPayloads = List.of();
    }

    String wamid;
    try {
      // The memoized supplier runs inside the try: a failed media upload marks this message
      // FAILED like any synchronous send rejection instead of aborting the whole run.
      wamid = whatsapp.sendTemplate(
          bot.whatsappPhoneNumberId().orElseThrow(),
          convo.jid(),
          new WhatsappGateway.TemplateMessage(
              templateName, language, List.of(), resolved, buttonPayloads,
              headerImageMediaId.get()));
    } catch (RuntimeException ex) {
      // Synchronous Cloud API rejection (e.g. wrong number of template params): no wamid, no
      // statuses webhook will ever arrive — mark FAILED here so it doesn't masquerade as SENT.
      conversations.markMessageFailed(persisted.id(), failureText(ex));
      log.log(Level.WARNING,
          "[daily-reminder] template send failed convo=" + convo.id().value() + ": " + ex);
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

  /** Frames the LLM call with today/tomorrow date+day-of-week and the current local time so the
   *  owner's instruction can encode day or cutoff rules (e.g. "if it's Sat/Sun mention next
   *  Monday's dish", "after 10:00 mention tomorrow's"). The instruction is the authoritative
   *  source of WHAT to say — the LLM is told to follow it verbatim rather than impose its own
   *  day or schedule logic. */
  private static String buildPrompt(
      String instruction, ZonedDateTime localNow, LocalDate deliverable, String language) {
    ZonedDateTime tomorrow = localNow.plusDays(1);
    String todayDay = dayName(localNow.getDayOfWeek(), language);
    String tomorrowDay = dayName(tomorrow.getDayOfWeek(), language);
    String todayDate = localNow.toLocalDate().toString();
    String tomorrowDate = tomorrow.toLocalDate().toString();
    String currentTime = String.format(
        java.util.Locale.ROOT, "%02d:%02d", localNow.getHour(), localNow.getMinute());
    boolean deliverableLaterThanToday =
        deliverable != null && deliverable.isAfter(localNow.toLocalDate());

    if ("en".equals(language)) {
      String availability = deliverable == null ? "" :
          "  - Next available open / order-delivery day: "
              + dayName(deliverable.getDayOfWeek(), language) + ", " + deliverable + "\n";
      String availabilityRule = deliverable == null ? "" :
          (deliverableLaterThanToday
              ? "The business is CLOSED today (or past today's cutoff): you MUST make clear that "
                  + "any order, booking, delivery or service is for the next available day above "
                  + "(" + dayName(deliverable.getDayOfWeek(), language) + ", " + deliverable
                  + "), NOT today. Never imply same-day availability. "
              : "Today is an open day: orders/service are for today. ")
              + "Use that day verbatim from the context above.\n\n";
      return "You are writing a short proactive reminder (2–3 sentences) to a WhatsApp customer "
          + "who opted in.\n\n"
          + "AUTHORITATIVE DATE CONTEXT (the customer's bot timezone):\n"
          + "  - Today: " + todayDay + ", " + todayDate + "\n"
          + "  - Tomorrow: " + tomorrowDay + ", " + tomorrowDate + "\n"
          + availability
          + "  - Current local time: " + currentTime + "\n\n"
          + availabilityRule
          + "The dates above are the GROUND TRUTH for this message. If the owner's instruction "
          + "below mentions any specific date, day name, or 'today is X' / 'tomorrow is Y' "
          + "phrasing, those are EXAMPLES OR STALE TEXT — ignore them and use the dates above "
          + "instead. The owner instruction is the source of WHAT to say (content, rules, "
          + "tone); the dates above are the source of WHEN.\n\n"
          + "Follow the owner's instruction LITERALLY. The instruction defines the entire "
          + "domain of this bot — it could be about a daily dish, a fitness tip, a horoscope, "
          + "a stock update, a class schedule, or anything else. Don't make assumptions about "
          + "the domain beyond what the instruction states. Do not invent your own day-skip "
          + "rules — the scheduler already decided to send today. Use the bot's persona/voice "
          + "and stay concise.\n\n"
          + "Owner instruction:\n"
          + instruction;
    }
    String availability = deliverable == null ? "" :
        "  - Próximo día disponible (apertura / entrega de pedidos): "
            + dayName(deliverable.getDayOfWeek(), language) + ", " + deliverable + "\n";
    String availabilityRule = deliverable == null ? "" :
        (deliverableLaterThanToday
            ? "El negocio está CERRADO hoy (o ya pasó el cierre de hoy): DEBES dejar claro que "
                + "cualquier pedido, reserva, entrega o servicio es para el próximo día disponible "
                + "de arriba (" + dayName(deliverable.getDayOfWeek(), language) + ", " + deliverable
                + "), NO para hoy. Nunca insinúes disponibilidad para el mismo día. "
            : "Hoy es un día de apertura: los pedidos/servicios son para hoy. ")
            + "Usa ese día tal cual del contexto de arriba.\n\n";
    return "Vas a escribir un recordatorio proactivo y corto (2–3 frases) a un cliente de "
        + "WhatsApp que se ha apuntado.\n\n"
        + "CONTEXTO DE FECHA AUTORITATIVO (zona horaria del bot):\n"
        + "  - Hoy: " + todayDay + ", " + todayDate + "\n"
        + "  - Mañana: " + tomorrowDay + ", " + tomorrowDate + "\n"
        + availability
        + "  - Hora local actual: " + currentTime + "\n\n"
        + availabilityRule
        + "Las fechas de arriba son la VERDAD ABSOLUTA para este mensaje. Si la instrucción "
        + "del propietario más abajo menciona alguna fecha concreta, nombre de día o frases "
        + "tipo 'hoy es X' / 'mañana es Y', son EJEMPLOS O TEXTO OBSOLETO — ignóralas y usa "
        + "las fechas de arriba. La instrucción del propietario es la fuente de QUÉ decir "
        + "(contenido, reglas, tono); las fechas de arriba son la fuente de CUÁNDO.\n\n"
        + "Sigue LITERALMENTE la instrucción del propietario. La instrucción define el dominio "
        + "completo de este bot — puede tratar de un plato del día, un consejo de "
        + "entrenamiento, un horóscopo, una actualización bursátil, un horario de clases o "
        + "cualquier otra cosa. No hagas suposiciones sobre el dominio más allá de lo que "
        + "diga la instrucción. No inventes reglas propias sobre qué días enviar o saltar — "
        + "el planificador ya decidió enviar hoy. Usa el tono y la personalidad del bot y "
        + "sé conciso.\n\n"
        + "Instrucción del propietario:\n"
        + instruction;
  }

  /** The bot's next available delivery/service day (today if open and before the cutoff, else the
   *  next open day), formatted as "&lt;weekday&gt; &lt;ISO date&gt;" in the bot's language for a
   *  {@link Bot#TEMPLATE_PARAM_NEXT_DAY} slot. Reuses {@link BatchServiceDates#accepting} so the
   *  reminder's stated day matches what orders are actually accepted for. */
  private static String nextDeliverableDay(Bot bot, Instant now, String language) {
    ZoneId zone = serviceZone(bot);
    LocalDate day = BatchServiceDates.accepting(bot, now, zone);
    return dayName(day.getDayOfWeek(), language) + " " + day;
  }

  /** A sentence-ready phrase for the {@link Bot#TEMPLATE_PARAM_SERVICE_DAY} slot: "Hoy"/"Today"
   *  when an order placed now is served today (open day, before the cutoff), else the
   *  article-prefixed day name ("El lunes"/"Monday"). Designed to start a reminder sentence —
   *  "{{service_day}} en Cocina Ejemplo preparamos …". */
  static String serviceDayPhrase(Bot bot, Instant now, String language) {
    ZoneId zone = serviceZone(bot);
    LocalDate serviceDate = BatchServiceDates.accepting(bot, now, zone);
    LocalDate today = now.atZone(zone).toLocalDate();
    boolean isToday = serviceDate.equals(today);
    if ("en".equals(language)) {
      String day = dayName(serviceDate.getDayOfWeek(), language); // already capitalised
      return isToday ? "Today" : day;
    }
    String day = dayName(serviceDate.getDayOfWeek(), language); // lowercase, e.g. "lunes"
    return isToday ? "Hoy" : "El " + day;
  }

  private static ZoneId serviceZone(Bot bot) {
    return bot.operatingHoursTimezone()
        .or(bot::dailyReminderTimezone)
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
}
