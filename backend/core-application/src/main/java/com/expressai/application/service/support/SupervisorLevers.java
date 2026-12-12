package com.expressai.application.service.support;

import com.expressai.application.port.out.ActivityRepository;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.application.port.out.OwnerActionLogRepository;
import com.expressai.application.port.out.OwnerAiGateway.ToolCall;
import com.expressai.application.port.out.OwnerThreadMessenger;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.entity.OwnerActionRecord;
import com.expressai.domain.enums.ConversationChannel;
import com.expressai.domain.id.ConversationId;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import org.springframework.stereotype.Component;

/** The four things the supervisor may do on its own, all to one customer conversation and all
 *  reversible. Scope is enforced here, never left to the prompt, because the model deciding to
 *  pull a lever has been reading text that customers wrote. Every applied lever is recorded in
 *  the action log and posted to the owner thread. */
@Component
public class SupervisorLevers {

  public static final Set<String> TOOLS = Set.of("leave_supervisor_note", "pause_conversation",
      "resume_conversation", "flag_conversation");

  private final ConversationRepository conversations;
  private final ActivityRepository activity;
  private final OwnerActionLogRepository actionLog;
  private final OwnerThreads ownerThreads;
  private final OwnerThreadMessenger messenger;
  private final IdGenerator ids;

  public SupervisorLevers(ConversationRepository conversations, ActivityRepository activity,
      OwnerActionLogRepository actionLog, OwnerThreads ownerThreads,
      OwnerThreadMessenger messenger, IdGenerator ids) {
    this.conversations = Objects.requireNonNull(conversations);
    this.activity = Objects.requireNonNull(activity);
    this.actionLog = Objects.requireNonNull(actionLog);
    this.ownerThreads = Objects.requireNonNull(ownerThreads);
    this.messenger = Objects.requireNonNull(messenger);
    this.ids = Objects.requireNonNull(ids);
  }

  /**
   * @param acting the owner thread whose turn pulled the lever; its action log gets the record
   * @param allowed during a wake, the conversations its events named; null when the owner is
   *     chatting
   * @return the tool result, starting "Error" when nothing changed
   */
  public String apply(Bot bot, Conversation acting, ToolCall call, Instant now,
      Set<ConversationId> allowed) {
    String raw = text(call, "conversation_id");
    String reason = text(call, "reason");
    if (raw == null || reason == null) {
      return "Error: conversation_id and reason are required.";
    }
    ConversationId id = ConversationId.of(raw);
    // Another assistant's conversation is "unknown", exactly like one that never existed.
    Conversation target = conversations.findById(id)
        .filter(c -> c.botId().equals(bot.id()))
        .orElse(null);
    if (target == null) {
      return "Error: unknown conversation " + raw;
    }
    if (target.isOwnerAdmin() || target.channel() == ConversationChannel.DASHBOARD
        || target.channel() == ConversationChannel.WEB) {
      return "Error: that thread is not a customer conversation you may act on.";
    }
    if (allowed != null && !allowed.contains(id)) {
      return "Error: this wake is not about that conversation. Mention it to the owner instead.";
    }

    Instant at = now.truncatedTo(ChronoUnit.MICROS);
    boolean en = "en".equalsIgnoreCase(bot.language());
    String who = OwnerConversationAlerts.snippet(OwnerConversationAlerts.contactLabel(target))
        + " (" + target.channel().name().toLowerCase(Locale.ROOT) + ")";
    String done;
    try {
      switch (call.name()) {
        case "leave_supervisor_note" -> {
          String note = text(call, "note");
          if (note == null) {
            return "Error: note is required.";
          }
          target.leaveSupervisorNote(note, at);
          done = (en ? "📝 Note for the next reply to " : "📝 Nota para la próxima respuesta a ")
              + who + ": " + target.supervisorNote().orElseThrow();
        }
        case "pause_conversation" -> {
          if (target.isBotPaused()) {
            // Never re-stamp: that would turn the owner's own pause into one we may lift.
            return "Error: that conversation is already paused.";
          }
          target.pauseBot(at);
          done = (en ? "⏸️ Paused the assistant for " : "⏸️ He pausado el asistente con ") + who;
        }
        case "resume_conversation" -> {
          if (!target.isBotPaused()) {
            return "Error: that conversation is not paused.";
          }
          if (target.isPausedByContact()) {
            return "Error: that contact is muted, so the contact list controls it. The owner "
                + "unmutes them in Settings → General → Contacts.";
          }
          if (!activity.pausedByHandoffOrSupervisor(id, target.botPausedAt().orElseThrow())) {
            return "Error: the owner paused or took over that conversation; only they resume it.";
          }
          target.resumeBot(at);
          done = (en ? "▶️ Resumed the assistant for " : "▶️ He reanudado el asistente con ") + who;
        }
        case "flag_conversation" -> {
          target.flag(reason, at);
          done = (en ? "🚩 Flagged " : "🚩 He marcado la conversación con ") + who;
        }
        default -> {
          return "Error: unknown tool " + call.name();
        }
      }
    } catch (IllegalArgumentException tooLong) {
      return "Error: " + tooLong.getMessage();
    }

    conversations.save(target);
    String line = done + (en ? ". Why: " : ". Motivo: ") + OwnerConversationAlerts.snippet(reason);
    actionLog.append(new OwnerActionRecord(ids.newId(), acting.id(), call.name(),
        "[" + id.value() + "] " + line, OwnerActionRecord.Status.EXECUTED, null, at,
        OwnerActionRecord.Actor.SUPERVISOR, id));
    messenger.post(bot, ownerThreads.open(bot), line, now, true);
    return "Done and reported to the owner: " + line;
  }

  private static String text(ToolCall call, String key) {
    Object value = call.args() == null ? null : call.args().get(key);
    String text = value == null ? "" : String.valueOf(value).strip();
    return text.isEmpty() ? null : text;
  }
}
