package com.expressai.application.port.in;

import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import java.time.Instant;

/** Writes owner conversation alert events from the customer path (spec
 *  2026-09-01-owner-conversation-alerts). Both methods are best-effort: they never throw, because
 *  the customer has already been (or is about to be) answered and an alert must not change that. */
public interface RecordOwnerConversationEventUseCase {

  /** Called after the customer reply has been sent. {@code consumedThrough} is the last customer
   *  message this turn consumed ({@code BurstTail.Turn.consumedThrough}); the visit rule walks
   *  back from it. Writes NEW_CUSTOMER / RETURNING, or nothing for a same-visit burst. */
  void recordVisit(Bot bot, Conversation conversation, Instant consumedThrough,
      String customerText, Instant now);

  /** Called from the {@code request_human_handoff} tool after the pause is committed. */
  void recordHandoff(Bot bot, Conversation conversation, String reason, Instant now);

  /** Spec 2026-09-09 §4: a MUTED contact wrote and the bot stayed silent. Called by the ingest
   *  guard BEFORE the bubble is appended, so the thread's newest USER message is the previous
   *  one and the 1h rule has its anchor. Same gates as {@link #recordVisit}; NEW_ONLY writes
   *  only a first-ever message. Never throws. */
  void recordMutedContactMessage(Bot bot, Conversation conversation, String customerText,
      Instant now);
}
