package com.expressai.application.service.support;

import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.entity.OwnerConversationEvent;
import com.expressai.domain.entity.OwnerConversationEvent.Kind;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Copy for owner conversation alerts (spec 2026-09-01-owner-conversation-alerts). One place,
 *  so the worker tick and the ingest-side flush render byte-identical text, the same reason
 *  {@link EmailReplyAlerts} exists. */
public final class OwnerConversationAlerts {

  public static final String TEMPLATE_NAME = "owner_activity_alert";
  public static final String REMINDER_TEMPLATE_NAME = "owner_reminder";
  public static final int SNIPPET_MAX = 160;
  public static final int MAX_LINES = 8;

  private OwnerConversationAlerts() {}

  /** Whitespace runs collapse to one space, control characters go, trimmed, capped at
   *  {@link #SNIPPET_MAX}. Returns {@code ""} for null/blank input. Same rules as
   *  {@link EmailReplyAlerts#sanitize} so a snippet is template-param safe too. */
  public static String snippet(String raw) {
    if (raw == null) {
      return "";
    }
    String collapsed = raw.replaceAll("\\s+", " ");
    StringBuilder out = new StringBuilder(collapsed.length());
    collapsed.codePoints()
        .filter(cp -> cp == ' ' || !Character.isISOControl(cp))
        .forEach(out::appendCodePoint);
    String trimmed = out.toString().trim();
    if (trimmed.codePointCount(0, trimmed.length()) <= SNIPPET_MAX) {
      return trimmed;
    }
    return trimmed.substring(0, trimmed.offsetByCodePoints(0, SNIPPET_MAX));
  }

  /** Profile name, else the operator's display label, else the number's digits: never the raw
   *  jid with its {@code @s.whatsapp.net} suffix. */
  public static String contactLabel(Conversation c) {
    return c.contactName()
        .or(c::displayPhone)
        .orElseGet(() -> c.jid().value().split("@")[0]);
  }

  public static String digest(Bot bot, List<OwnerConversationEvent> events, Instant now) {
    return digest(bot, events, now, false);
  }

  public static String digest(Bot bot, List<OwnerConversationEvent> events, Instant now,
      boolean manager) {
    boolean va = manager && "va".equalsIgnoreCase(bot.language());
    boolean en = EmailReplyAlerts.isEnglish(bot);
    List<OwnerConversationEvent> merged = mergePerConversation(events);
    Instant oldest = merged.stream().map(OwnerConversationEvent::occurredAt)
        .min(Instant::compareTo).orElse(now);
    long minutes = Math.max(1, Duration.between(oldest, now).toMinutes());
    StringBuilder sb = new StringBuilder();
    sb.append(en
        ? "💬 Customer activity (last " + minutes + " min):"
        : va ? "💬 Activitat amb clients (últims " + minutes + " min):"
        : "💬 Actividad con clientes (últimos " + minutes + " min):");
    int shown = 0;
    for (OwnerConversationEvent e : merged) {
      if (shown == MAX_LINES) {
        break;
      }
      sb.append('\n').append(line(e, en, va, now));
      shown++;
    }
    int rest = merged.size() - shown;
    if (rest > 0) {
      sb.append('\n').append(en ? "…and " + rest + " more." : va ? "…i " + rest + " més." : "…y " + rest + " más.");
    }
    sb.append('\n').append(en ? "Ask me about any of them." : va ? "Pregunta’m per qualsevol d’ells." : "Pregúntame por cualquiera de ellos.");
    return sb.toString();
  }

  /** Oldest first; a conversation with a HANDOFF in the batch renders only that line. */
  private static List<OwnerConversationEvent> mergePerConversation(
      List<OwnerConversationEvent> events) {
    Map<String, OwnerConversationEvent> byConversation = new LinkedHashMap<>();
    List<OwnerConversationEvent> sorted = new ArrayList<>(events);
    sorted.sort((a, b) -> a.occurredAt().compareTo(b.occurredAt()));
    for (OwnerConversationEvent e : sorted) {
      String key = e.conversationId().value();
      OwnerConversationEvent existing = byConversation.get(key);
      if (existing == null || e.kind() == Kind.HANDOFF) {
        byConversation.put(key, e);
      }
    }
    return new ArrayList<>(byConversation.values());
  }

  private static String line(OwnerConversationEvent e, boolean en, boolean va, Instant now) {
    String quoted = en ? "\"" + e.snippet() + "\"" : "«" + e.snippet() + "»";
    return switch (e.kind()) {
      case NEW_CUSTOMER -> "🆕 " + e.contactLabel() + " — " + quoted;
      case RETURNING -> "🔁 " + e.contactLabel() + " (" + returningFacts(e, en, va, now) + ") — "
          + quoted;
      case HANDOFF -> en
          ? "🙋 " + e.contactLabel() + " needs a person — the bot is paused on that chat"
          : va ? "🙋 " + e.contactLabel() + " necessita una persona. El bot està en pausa."
          : "🙋 " + e.contactLabel()
              + " necesita a una persona — el bot está en pausa en ese chat";
      case MUTED_CONTACT -> "🔇 " + e.contactLabel()
          + (en ? " (muted contact) — " : va ? " (contacte silenciat) — " : " (contacto silenciado) — ") + quoted;
    };
  }

  private static String returningFacts(OwnerConversationEvent e, boolean en, boolean va, Instant now) {
    String orders = en
        ? e.orderCount() + (e.orderCount() == 1 ? " order" : " orders")
        : va ? e.orderCount() + (e.orderCount() == 1 ? " comanda" : " comandes")
        : e.orderCount() + (e.orderCount() == 1 ? " pedido" : " pedidos");
    if (e.previousVisitAt() == null) {
      return orders;
    }
    long days = Duration.between(e.previousVisitAt(), now).toDays();
    String seen = days < 1
        ? (en ? "last seen today" : va ? "última visita hui" : "última visita hoy")
        : (en ? "last seen " + days + " d ago" : va ? "última visita fa " + days + " dies" : "última visita hace " + days + " d");
    return orders + ", " + seen;
  }

  /** {@code [distinct conversations, new customers, handoffs]} as strings: Meta wants text
   *  params, and counts can never be empty or carry a newline. */
  public static List<String> templateParams(List<OwnerConversationEvent> events) {
    Set<String> conversations = new HashSet<>();
    long fresh = 0;
    long handoffs = 0;
    for (OwnerConversationEvent e : events) {
      conversations.add(e.conversationId().value());
      if (e.kind() == Kind.NEW_CUSTOMER) fresh++;
      if (e.kind() == Kind.HANDOFF) handoffs++;
    }
    return List.of(String.valueOf(conversations.size()), String.valueOf(fresh),
        String.valueOf(handoffs));
  }

  public static String templateBody(String language) {
    return "en".equals(language)
        ? "💬 {{1}} customer conversations since you last wrote ({{2}} new, {{3}} handoffs). "
            + "Message me and I'll tell you what they wanted."
        : "💬 {{1}} conversaciones con clientes desde tu último mensaje ({{2}} nuevos, {{3}} "
            + "traspasos). Escríbeme y te cuento qué querían.";
  }

  public static String reminderTemplateBody(String language) {
    return "en".equals(language)
        ? "⏰ Your reminder for “{{1}}” is due."
        : "⏰ Te recuerdo «{{1}}» como me pediste.";
  }

  public static List<String> templateExamples() {
    return List.of("3", "1", "1");
  }
}
