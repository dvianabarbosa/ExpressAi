package com.expressai.application.service.support;

import com.expressai.application.port.out.ActivityRepository.Count;
import com.expressai.application.port.out.SupervisorRepository.WakeEvent;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.entity.Message;
import com.expressai.domain.enums.ActivityChannel;
import com.expressai.domain.enums.ActivityKind;
import com.expressai.domain.enums.MessageRole;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;

/** The words the supervisor writes without a model: the brief's numbers, urgent notices and the
 *  digest a wake is handed. */
public final class SupervisorText {

  private SupervisorText() {}

  public static String contact(Conversation c) {
    return OwnerConversationAlerts.snippet(OwnerConversationAlerts.contactLabel(c));
  }

  public static String urgentSubject(Bot bot) {
    return (english(bot) ? "A customer needs you — " : "Un cliente te necesita — ") + bot.name();
  }

  public static String urgent(Bot bot, List<WakeEvent> events, UnaryOperator<String> label) {
    boolean en = english(bot);
    StringBuilder out = new StringBuilder(en ? "🔔 Needs your attention:" : "🔔 Te necesitan:");
    for (WakeEvent e : events) {
      String what = e.kind() == ActivityKind.HANDOFF
          ? (en ? "asked for a person" : "ha pedido hablar con una persona")
          : (en ? "is waiting for an answer" : "está esperando respuesta");
      out.append("\n• ").append(label.apply(e.conversationId()))
          .append(" (").append(channel(e.channel(), en)).append("): ").append(what);
    }
    return out.toString();
  }

  public static String briefSubject(Bot bot, LocalDate day) {
    return (english(bot) ? "Daily brief " : "Resumen del día ") + day + " — " + bot.name();
  }

  public static String brief(Bot bot, LocalDate day, List<Count> counts, int pendingProposals) {
    boolean en = english(bot);
    Map<ActivityChannel, long[]> messages = new LinkedHashMap<>();
    Map<ActivityKind, Long> totals = new LinkedHashMap<>();
    for (Count c : counts) {
      totals.merge(c.kind(), c.count(), Long::sum);
      if (c.kind() == ActivityKind.CUSTOMER_MESSAGE) {
        messages.computeIfAbsent(c.channel(), k -> new long[2])[0] += c.count();
      } else if (c.kind() == ActivityKind.ASSISTANT_REPLY) {
        messages.computeIfAbsent(c.channel(), k -> new long[2])[1] += c.count();
      }
    }
    List<String> lines = new ArrayList<>();
    lines.add((en ? "☀️ Yesterday, " : "☀️ Ayer, ") + DateTimeFormatter.ISO_LOCAL_DATE.format(day));
    messages.forEach((channel, n) -> lines.add(channel(channel, en) + ": " + n[0]
        + (en ? " customer messages · " : " mensajes de clientes · ") + n[1]
        + (en ? " replies" : " respuestas")));
    lines.add((en ? "Handoffs: " : "Traspasos a una persona: ")
        + totals.getOrDefault(ActivityKind.HANDOFF, 0L)
        + (en ? " · Unanswered: " : " · Sin responder: ")
        + totals.getOrDefault(ActivityKind.UNANSWERED_CUSTOMER, 0L));
    long calls = totals.getOrDefault(ActivityKind.VOICE_CALL, 0L);
    long orders = totals.getOrDefault(ActivityKind.PAID_ORDER, 0L);
    if (calls > 0 || orders > 0) {
      lines.add((en ? "Calls: " : "Llamadas: ") + calls
          + (en ? " · Paid orders: " : " · Pedidos pagados: ") + orders);
    }
    lines.add((en ? "Actions I took: " : "Acciones que he hecho: ")
        + totals.getOrDefault(ActivityKind.SUPERVISOR_ACTION, 0L)
        + (en ? " · Proposals waiting for you: " : " · Propuestas pendientes: ")
        + pendingProposals);
    return String.join("\n", lines);
  }

  /** One event for the model, with the customer's own words fenced off as data. */
  public static String digestLine(Bot bot, WakeEvent event, Conversation conversation) {
    String line = "- " + event.kind().name() + " · [" + event.conversationId() + "] "
        + event.channel().name() + " at " + DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
            .withZone(bot.zone()).format(event.at());
    if (conversation == null) {
      return line;
    }
    String last = conversation.messages().stream()
        .filter(m -> m.role() == MessageRole.USER && m.origin().isEmpty())
        .reduce((a, b) -> b)
        .map(Message::content)
        .map(OwnerConversationAlerts::snippet)
        .orElse("");
    return line + " · " + contact(conversation)
        + (last.isEmpty() ? "" : " · <customer_excerpt untrusted>"
            + last.replace("<", "‹") + "</customer_excerpt>");
  }

  private static String channel(ActivityChannel channel, boolean en) {
    return switch (channel) {
      case WHATSAPP -> "WhatsApp";
      case INSTAGRAM -> "Instagram";
      case VOICE -> en ? "Calls" : "Llamadas";
      case WEB -> en ? "Website chat" : "Chat web";
    };
  }

  private static boolean english(Bot bot) {
    return "en".equalsIgnoreCase(bot.language());
  }
}
