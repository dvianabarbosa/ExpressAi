package com.expressai.application.service;

import com.expressai.application.port.in.SendWeeklyMealPlansUseCase;
import com.expressai.application.port.out.AiGateway;
import com.expressai.application.port.out.AiGateway.AiRequest;
import com.expressai.application.port.out.AiGateway.AiResult;
import com.expressai.application.port.out.AiGateway.ToolCall;
import com.expressai.application.port.out.BotDocumentStorageGateway;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.application.port.out.WhatsappGateway;
import com.expressai.application.service.support.MealPlanCalendar;
import com.expressai.application.service.support.MealPlanCalendarDelivery;
import com.expressai.application.spend.SpendAttribution;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.entity.Message;
import com.expressai.domain.enums.ConversationChannel;
import com.expressai.domain.id.MessageId;
import com.expressai.domain.valuetype.MealPlannerSettings;
import java.lang.System.Logger;
import java.lang.System.Logger.Level;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Objects;
import org.springframework.stereotype.Service;

/** Pushes the personalised weekly meal plan to every subscribed customer of every MEAL_PLANNER
 *  bot whose send moment has arrived. Runs on the same ~15-minute tick as the other proactive
 *  sends; a subscription is "due" when its local send day/hour has passed and nothing was sent
 *  yet that local day ({@link MealPlannerSettings#dueAt}), which makes the job idempotent under
 *  restarts and tolerant of missed ticks.
 *
 *  <p>Free-form AI text is only deliverable inside WhatsApp's 24h service window; there is no
 *  approved meal-plan template (yet). A due plan outside the window is deliberately NOT claimed:
 *  it keeps retrying every tick for the rest of the send day, so it goes out the moment the
 *  customer messages and reopens the window, and otherwise falls off at local midnight (the
 *  customer can always ask for their plan in chat).
 *
 *  <p>Claim ordering mirrors {@link SendDailyRemindersService}: generate first (an LLM hiccup
 *  costs nothing — it retries next tick), then persist the message + {@code lastSentDate} claim,
 *  then perform the network send — so a crash between save and send drops one week's plan rather
 *  than double-sending. */
@Service
public final class SendWeeklyMealPlansService implements SendWeeklyMealPlansUseCase {

  private static final Logger log = System.getLogger(SendWeeklyMealPlansService.class.getName());

  private final BotRepository bots;
  private final ConversationRepository conversations;
  private final WhatsappGateway whatsapp;
  private final AiGateway ai;
  private final Clock clock;
  private final IdGenerator ids;
  private final BotDocumentStorageGateway storage;

  public SendWeeklyMealPlansService(
      BotRepository bots,
      ConversationRepository conversations,
      WhatsappGateway whatsapp,
      AiGateway ai,
      Clock clock,
      IdGenerator ids,
      BotDocumentStorageGateway storage) {
    this.bots = Objects.requireNonNull(bots);
    this.conversations = Objects.requireNonNull(conversations);
    this.whatsapp = Objects.requireNonNull(whatsapp);
    this.ai = Objects.requireNonNull(ai);
    this.clock = Objects.requireNonNull(clock);
    this.ids = Objects.requireNonNull(ids);
    this.storage = Objects.requireNonNull(storage);
  }

  @Override
  public Result run() {
    Instant now = clock.now();
    List<Bot> planners = bots.findAllWithCapability(Bot.CAPABILITY_MEAL_PLANNER);
    int sent = 0;
    for (Bot bot : planners) {
      if (VacationOutboundPolicy.suppressed(bot, now)) continue;
      if (bot.whatsappPhoneNumberId().isEmpty()) continue;
      ZonedDateTime localNow = now.atZone(botZone(bot));
      for (Conversation convo : conversations.findWithMealPlannerEnabled(bot.id())) {
        // Plans go out via WhatsApp; the planner tool is off on Instagram — defensive skip in
        // case a thread ever ends up flagged.
        if (convo.channel() != ConversationChannel.WHATSAPP) continue;
        if (convo.isBotPaused()) continue;
        MealPlannerSettings settings = convo.mealPlanner().orElse(null);
        if (settings == null || !settings.dueAt(localNow)) continue;
        if (!convo.withinServiceWindow(now)) {
          log.log(Level.INFO,
              "[meal-plan] skip convo=" + convo.id().value()
                  + " — outside 24h window; will retry until local midnight");
          continue;
        }
        if (deliverPlan(bot, convo, settings, localNow, now)) {
          sent++;
        }
      }
    }
    return new Result(planners.size(), sent);
  }

  /** Best-effort per customer: a failed LLM call leaves the claim unstamped (retried next tick);
   *  a failed send after the claim marks the message FAILED and costs this week's plan. */
  private boolean deliverPlan(
      Bot bot, Conversation convo, MealPlannerSettings settings,
      ZonedDateTime localNow, Instant now) {
    try (var spend = SpendAttribution.forBot(bot.id().value())) {
      return deliverPlanUnscoped(bot, convo, settings, localNow, now);
    }
  }

  private boolean deliverPlanUnscoped(
      Bot bot, Conversation convo, MealPlannerSettings settings,
      ZonedDateTime localNow, Instant now) {
    AiResult result;
    try {
      // Full request with the meal-planner flags on: the model gets the MEAL PLANNER prompt
      // section, this customer's profile in the dynamic context, and the planner tools — its
      // send_meal_plan_calendar call is how the .ics attachment below gets its structured dates.
      result = ai.processMessage(new AiRequest(
          bot.personality(),
          List.of(),
          buildPrompt(settings, localNow, bot.language()),
          List.of(),
          List.of(),
          false,
          false,
          null,
          List.of(),
          false,
          null,
          null,
          null,
          null,
          false,
          false,
          false,
          false,
          true,
          settings.promptSummary()));
    } catch (RuntimeException ex) {
      log.log(Level.WARNING,
          "[meal-plan] generation failed convo=" + convo.id().value() + ": " + ex);
      return false;
    }
    String text = result.reply();
    if (text == null || text.isBlank()) return false;

    Message persisted = convo.appendAssistantMessage(
        MessageId.of(ids.newId()), text, now, com.expressai.domain.enums.MessageOrigin.BULK);
    convo.updateMealPlanner(settings.markSent(localNow.toLocalDate()), now);
    conversations.save(convo);

    String wamid;
    try {
      wamid = whatsapp.sendText(bot.whatsappPhoneNumberId().orElseThrow(), convo.jid(), text);
    } catch (RuntimeException ex) {
      conversations.markMessageFailed(persisted.id(), failureText(ex));
      log.log(Level.WARNING,
          "[meal-plan] send failed convo=" + convo.id().value() + ": " + ex);
      return false;
    }
    if (wamid != null) {
      conversations.attachWabaMessageId(persisted.id(), wamid);
    }
    deliverCalendar(bot, convo, result.toolCalls(), now);
    return true;
  }

  /** Ships the .ics attachment from the model's {@code send_meal_plan_calendar} call, riding
   *  behind the plan text. Strictly best-effort: the plan is already delivered and claimed, so a
   *  malformed tool call or a WhatsApp media failure only costs the attachment, never the plan. */
  private void deliverCalendar(Bot bot, Conversation convo, List<ToolCall> toolCalls, Instant now) {
    if (toolCalls == null) return;
    for (ToolCall tc : toolCalls) {
      if (!"send_meal_plan_calendar".equals(tc.name())) continue;
      try {
        List<MealPlanCalendar.Event> events = MealPlanCalendar.parseEvents(tc.args());
        MealPlanCalendarDelivery.Delivered delivered =
            new MealPlanCalendarDelivery(whatsapp, storage, ids)
                .deliver(bot, convo, events, now,
                    com.expressai.domain.enums.MessageOrigin.BULK);
        conversations.save(convo);
        if (delivered.wamid() != null) {
          conversations.attachWabaMessageId(delivered.message().id(), delivered.wamid());
        }
      } catch (RuntimeException ex) {
        log.log(Level.WARNING,
            "[meal-plan] calendar attachment failed convo=" + convo.id().value() + ": " + ex);
      }
      return;
    }
  }

  /** One-shot generation prompt. The bot's persona (which carries the business's current menu —
   *  see the convention of keeping all knowledge in {@code bots.personality}) rides
   *  in as the system personality; this user message supplies the customer profile and the same
   *  composition rules the in-chat MEAL PLANNER prompt section enforces. No tools are offered on
   *  this request, hence the explicit no-links rule — ordering happens when the customer replies. */
  private static String buildPrompt(
      MealPlannerSettings settings, ZonedDateTime localNow, String language) {
    String today = localNow.getDayOfWeek().name() + ", " + localNow.toLocalDate();
    String languageName = "en".equals(language) ? "English" : "Spanish";
    String businessDay = settings.noCookDay() != null
        ? "the customer's no-cook day (" + settings.noCookDay() + ")"
        : "one day of your choice (the customer didn't set a no-cook day — pick the most "
            + "convenient day given the business's menu)";
    return "You are writing this customer's WEEKLY MEAL PLAN — the proactive WhatsApp message "
        + "they subscribed to.\n\n"
        + "AUTHORITATIVE DATE CONTEXT (bot timezone): today is " + today + ". The plan covers "
        + "the next 7 days starting tomorrow.\n\n"
        + "CUSTOMER PROFILE: " + settings.promptSummary() + "\n\n"
        + "COMPOSITION RULES:\n"
        + "- One dinner suggestion per day, matched to the profile above.\n"
        + "- Exactly ONE day — " + businessDay + " — is covered by this business's own menu: "
        + "pick the single dish from the business's current menu (in your persona/instructions) "
        + "that best fits the profile, present that day as the one the business cooks for them, "
        + "and invite them to REPLY to this message to order it. Do NOT include any payment or "
        + "checkout link — you cannot generate links in this message; ordering happens when "
        + "they reply.\n"
        + "- Never feature more than one of the business's dishes.\n"
        + "- Every other day is a complete, genuinely useful suggestion with no strings "
        + "attached.\n"
        + "- Close by inviting adjustments — they can change any preference by replying.\n\n"
        + "CALENDAR FILE: in the SAME turn, also call the send_meal_plan_calendar tool with one "
        + "event per planned day, using exactly the dates and dishes of the plan in your "
        + "message — the customer then receives a calendar file alongside it. Call no other "
        + "tool. Your text reply IS the message that will be sent: always write it; never "
        + "reply with only a tool call.\n\n"
        + "FORMAT: a single WhatsApp message in " + languageName + ", in the bot's voice: short "
        + "greeting, one line per day (weekday name + dish), the business's day highlighted, "
        + "compact overall.";
  }

  /** Same zone chain as the other proactive senders — the bot has no meal-plan-specific
   *  timezone, so reuse whichever local clock the owner already configured. */
  private static ZoneId botZone(Bot bot) {
    return bot.operatingHoursTimezone()
        .or(bot::dailyReminderTimezone)
        .or(bot::orderCutoffTimezone)
        .map(ZoneId::of)
        .orElse(bot.zone());
  }

  /** A bounded, human-readable failure reason from a send exception. */
  private static String failureText(RuntimeException ex) {
    String msg = ex.getMessage();
    if (msg == null || msg.isBlank()) {
      msg = ex.getClass().getSimpleName();
    }
    return msg.length() > 1000 ? msg.substring(0, 1000) : msg;
  }
}
