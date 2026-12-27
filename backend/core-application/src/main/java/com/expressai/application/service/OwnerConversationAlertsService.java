package com.expressai.application.service;

import com.expressai.application.service.support.OwnerLines;
import com.expressai.application.port.in.RecordOwnerConversationEventUseCase;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.application.port.out.OwnerConversationEventRepository;
import com.expressai.application.service.support.OwnerConversationAlerts;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.entity.Message;
import com.expressai.domain.entity.OwnerConversationEvent;
import com.expressai.domain.entity.OwnerConversationEvent.Kind;
import com.expressai.domain.enums.MessageRole;
import com.expressai.domain.enums.OwnerAlertScope;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.springframework.stereotype.Service;

/** The visit rule (spec section 3). Deterministic, no AI: a conversation's first-ever inbound is
 *  a NEW_CUSTOMER event; an inbound after {@link #VISIT_GAP} of silence is a RETURNING event;
 *  anything closer is the same visit and writes nothing. Reads {@code conversation.messages()},
 *  the FULL list, never the checkpointed AI history, which would relabel every regular as new
 *  after their first delivered order. */
@Service
public class OwnerConversationAlertsService implements RecordOwnerConversationEventUseCase {

  private static final Logger log =
      Logger.getLogger(OwnerConversationAlertsService.class.getName());
  static final Duration VISIT_GAP = Duration.ofHours(1);

  private final OwnerLines lines;
  private final OwnerConversationEventRepository events;
  private final IdGenerator ids;

  public OwnerConversationAlertsService(OwnerConversationEventRepository events, IdGenerator ids, OwnerLines lines) {
    this.lines = lines;
    this.events = Objects.requireNonNull(events, "events");
    this.ids = Objects.requireNonNull(ids, "ids");
  }

  @Override
  public void recordVisit(Bot bot, Conversation conversation, Instant consumedThrough,
      String customerText, Instant now) {
    try {
      if (!bot.ownerAlertsEnabled() || !lines.hasPhone(bot)
          || bot.ownerAlertsScope() == OwnerAlertScope.HANDOFF_ONLY) {
        return;
      }
      Instant previous = previousInboundBefore(conversation.messages(), consumedThrough);
      Kind kind;
      if (previous == null) {
        kind = Kind.NEW_CUSTOMER;
      } else if (Duration.between(previous, now).compareTo(VISIT_GAP) >= 0) {
        kind = Kind.RETURNING;
      } else {
        return; // same visit
      }
      if (kind == Kind.RETURNING && bot.ownerAlertsScope() == OwnerAlertScope.NEW_ONLY) {
        return;
      }
      write(bot, conversation, kind, customerText, previous, now);
    } catch (RuntimeException ex) {
      log.log(Level.WARNING, "[owner-alerts] recordVisit failed for conversation "
          + conversation.id().value(), ex);
    }
  }

  @Override
  public void recordHandoff(Bot bot, Conversation conversation, String reason, Instant now) {
    try {
      if (!bot.ownerAlertsEnabled() || !lines.hasPhone(bot)) {
        return; // scope never hides a handoff; only the master switch does
      }
      write(bot, conversation, Kind.HANDOFF, reason, null, now);
    } catch (RuntimeException ex) {
      log.log(Level.WARNING, "[owner-alerts] recordHandoff failed for conversation "
          + conversation.id().value(), ex);
    }
  }

  @Override
  public void recordMutedContactMessage(Bot bot, Conversation conversation, String customerText,
      Instant now) {
    try {
      if (!bot.ownerAlertsEnabled() || !lines.hasPhone(bot)
          || bot.ownerAlertsScope() == OwnerAlertScope.HANDOFF_ONLY) {
        return;
      }
      Instant previous = newestInbound(conversation.messages());
      if (previous != null) {
        if (Duration.between(previous, now).compareTo(VISIT_GAP) < 0) {
          return; // same burst of writing
        }
        if (bot.ownerAlertsScope() == OwnerAlertScope.NEW_ONLY) {
          return;
        }
      }
      write(bot, conversation, Kind.MUTED_CONTACT, customerText, previous, now);
    } catch (RuntimeException ex) {
      log.log(Level.WARNING, "[owner-alerts] recordMutedContactMessage failed for conversation "
          + conversation.id().value(), ex);
    }
  }

  /** The newest USER message in the thread, or null. Unlike {@link #previousInboundBefore} it
   *  does not skip a trailing burst: on a muted thread there are no replies, so the trailing
   *  run of USER bubbles IS the history. */
  static Instant newestInbound(List<Message> messages) {
    for (int i = messages.size() - 1; i >= 0; i--) {
      if (messages.get(i).role() == MessageRole.USER) {
        return messages.get(i).createdAt();
      }
    }
    return null;
  }

  private void write(Bot bot, Conversation conversation, Kind kind, String text,
      Instant previousVisitAt, Instant now) {
    String snippet = OwnerConversationAlerts.snippet(text);
    if (snippet.isEmpty()) {
      snippet = "(sin texto)";
    }
    events.save(OwnerConversationEvent.pending(
        ids.newId(), bot.id(), conversation.id(), kind,
        OwnerConversationAlerts.contactLabel(conversation), snippet,
        conversation.completedOrderCount(), previousVisitAt, now));
  }

  /** The newest USER message strictly before this burst. The burst is the trailing run of USER
   *  messages ending at {@code consumedThrough}: walk back from the last USER message at or
   *  before that instant while the role stays USER, then the next USER message further back is
   *  the previous visit's last inbound. Null when there is none. Package-private for tests. */
  static Instant previousInboundBefore(List<Message> messages, Instant consumedThrough) {
    int i = messages.size() - 1;
    // Skip anything stamped after the burst (the reply this turn just appended).
    while (i >= 0 && (messages.get(i).role() != MessageRole.USER
        || messages.get(i).createdAt().isAfter(consumedThrough))) {
      i--;
    }
    // Skip the burst itself.
    while (i >= 0 && messages.get(i).role() == MessageRole.USER) {
      i--;
    }
    // Now find the previous USER message.
    while (i >= 0 && messages.get(i).role() != MessageRole.USER) {
      i--;
    }
    return i >= 0 ? messages.get(i).createdAt() : null;
  }
}
