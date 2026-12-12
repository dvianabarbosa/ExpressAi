package com.expressai.application.service;

import com.expressai.application.port.out.AiGateway.KnowledgeDocument;
import com.expressai.application.port.out.AiGateway.TextKnowledge;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.valuetype.DayHours;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;

/** Renders a bot's live "what are we selling today" state into the plain-text block the
 *  Instagram Lab creative model reads as {@code todayContext}. Pure function of the bot and a
 *  clock reading — no I/O, no state of its own.
 *
 *  <p>Every fact surfaced here (today's dish, its price) already has a single owner inside
 *  {@link Bot}: {@link Bot#dailyReminderValueFor} and its price sibling {@link Bot#rationPriceFor}
 *  resolve the "per-date override wins, else the weekly rotation" precedence used everywhere else
 *  the bot's "today" is asked about (the daily reminder, the batch pre-order directive). This
 *  class calls them rather than re-deriving that precedence, so the Lab can never show a
 *  different dish than the bot itself would quote a customer today. */
public final class InstagramLabContext {

  private InstagramLabContext() {}

  /** The bot's own notion of "today" — resolved in whichever timezone the bot actually reasons
   *  about its day in, not the caller's. The bot carries three unrelated timezone fields
   *  ({@code dailyReminderTimezone}, {@code orderCutoffTimezone}, {@code operatingHoursTimezone}),
   *  set independently by different settings panels, and silently guessing among them is how a
   *  real booking bug shipped once already. So the fallback chain is written exactly once, here:
   *  the daily-reminder timezone when set — this context exists to describe the day's dish, and
   *  that rotation is defined against the reminder zone — else the operating-hours timezone, else
   *  Europe/Madrid as the platform-wide default for a bot that configured neither. */
  private static ZoneId resolveZone(Bot bot) {
    String timezone = bot.dailyReminderTimezone()
        .or(bot::operatingHoursTimezone)
        .orElse("Europe/Madrid");
    return ZoneId.of(timezone);
  }

  /** Plain-text summary of what the bot is selling/doing today: today's dish and price, opening
   *  hours, order cutoff, and whether a vacation closure is live — whichever of those the bot has
   *  configured. Never null or empty; a bot with none of the optional data still produces a short,
   *  well-formed sentence so the model always has something to read. */
  public static String todayContext(Bot bot, Instant now) {
    ZoneId zone = resolveZone(bot);
    LocalDate today = now.atZone(zone).toLocalDate();

    StringBuilder text = new StringBuilder();

    bot.dailyReminderValueFor(today)
        .ifPresent(dish -> text.append("Hoy: ").append(dish).append(". "));

    bot.rationPriceFor(today)
        .filter(priceMinor -> priceMinor > 0)
        .ifPresent(priceMinor -> text.append("Precio: ")
            .append(String.format(Locale.ROOT, "%.2f €", priceMinor / 100.0))
            .append(". "));

    if (bot.operatingHoursEnabled()) {
      DayHours hours = bot.operatingHours().get(today.getDayOfWeek());
      if (hours != null) {
        text.append("Horario de hoy: ")
            .append(hours.open()).append(" a ").append(hours.close())
            .append(". ");
      } else {
        text.append("Hoy cerrado. ");
      }
    }

    if (bot.orderCutoffEnabled() && bot.orderCutoffHour().isPresent()) {
      int hour = bot.orderCutoffHour().orElseThrow();
      int minute = bot.orderCutoffMinute().orElse(0);
      text.append(String.format(Locale.ROOT, "Cierre de pedidos: %02d:%02d. ", hour, minute));
    }

    if (bot.onVacationAt(now)) {
      text.append("Cerrado temporalmente hoy (vacaciones). ");
    }

    String result = text.toString().trim();
    return result.isEmpty() ? "Sin datos adicionales configurados para hoy." : result;
  }

  /** How much of each knowledge document rides in the business-material block, and how much the
   *  whole block may hold. The block exists so the model can find one concrete angle on a day
   *  the owner gave no steer — an excerpt is plenty for that, and a full menu PDF's worth of
   *  text would drown the TODAY/personality context that grounds prices and claims. */
  static final int MATERIAL_PER_DOCUMENT_CHARS = 1500;
  static final int MATERIAL_TOTAL_CHARS = 4500;

  /** Plain-text digest of the bot's own material — its knowledge documents (text ones only; a
   *  PDF that never got text extracted has nothing to quote here) and its enabled capabilities —
   *  for the creative model to dig a post angle out of when the owner typed no note. Returns
   *  null when the bot has neither, so the prompt block is skipped entirely rather than
   *  rendered empty. */
  public static String businessMaterial(List<KnowledgeDocument> documents, List<String> capabilities) {
    StringBuilder text = new StringBuilder();
    if (documents != null) {
      for (KnowledgeDocument document : documents) {
        if (!(document instanceof TextKnowledge doc) || doc.text() == null || doc.text().isBlank()) {
          continue;
        }
        if (text.length() >= MATERIAL_TOTAL_CHARS) {
          break;
        }
        String body = doc.text().trim();
        if (body.length() > MATERIAL_PER_DOCUMENT_CHARS) {
          body = body.substring(0, MATERIAL_PER_DOCUMENT_CHARS) + "…";
        }
        text.append("— ").append(doc.filename()).append(":\n").append(body).append('\n');
      }
    }
    if (capabilities != null && !capabilities.isEmpty()) {
      text.append("Enabled services on this bot: ")
          .append(String.join(", ", capabilities)).append('\n');
    }
    String result = text.toString().trim();
    return result.isEmpty() ? null : result;
  }
}
