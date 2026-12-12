package com.expressai.application.spend;

import com.expressai.domain.entity.Conversation;
import com.expressai.domain.enums.MessageRole;
import java.time.Instant;
import java.time.ZoneId;

/** What a customer is told when the bot's account is over its monthly AI spend cap (spec
 *  2026-10-06-spend-cap §4): once per conversation per month, then silence. It never mentions
 *  money or plans — that is between ExpressAi and the owner, not the owner's customer. */
public final class SpendCapNotice {

  /** How far back a conversation is searched for an earlier notice. */
  static final int LOOKBACK_MESSAGES = 50;

  private SpendCapNotice() {}

  public static String text(String language) {
    return "en".equals(language)
        ? "Thanks for your message! Our automatic assistant is paused for the rest of the month,"
            + " so a person from the team will get back to you as soon as possible."
        : "¡Gracias por tu mensaje! Nuestro asistente automático está en pausa el resto del mes,"
            + " así que una persona del equipo te responderá lo antes posible.";
  }

  /** True when this conversation already got the notice this calendar month. */
  public static boolean alreadySent(Conversation conversation, String language, Instant now,
      ZoneId zone) {
    String notice = text(language);
    Instant monthStart = now.atZone(zone).toLocalDate().withDayOfMonth(1).atStartOfDay(zone)
        .toInstant();
    return conversation.recentMessagesForAiContext(LOOKBACK_MESSAGES).stream()
        .anyMatch(m -> m.role() == MessageRole.ASSISTANT && notice.equals(m.content())
            && !m.createdAt().isBefore(monthStart));
  }
}
