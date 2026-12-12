package com.expressai.application.port.out;

import com.expressai.domain.entity.WebChatMessage;
import com.expressai.domain.entity.WebChatSession;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.WebChatSessionId;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** Web chat relay sessions and bubbles (spec 2026-09-25-web-chat-relay-design). */
public interface WebChatRepository {

  void saveSession(WebChatSession session);

  /** Scoped to the bot: another bot's session id is simply not found. */
  Optional<WebChatSession> findSession(BotId botId, WebChatSessionId id);

  /** True when a session of this bot created at or after {@code since} already uses the code. */
  boolean codeInUseSince(BotId botId, String code, Instant since);

  /** Inserts and returns the row with its database-assigned {@code seq}. */
  WebChatMessage append(WebChatMessage message);

  /** Both directions, {@code seq > afterSeq}, oldest first. */
  List<WebChatMessage> findAfter(WebChatSessionId sessionId, long afterSeq);

  int countVisitorMessages(WebChatSessionId sessionId);

  /** VISITOR rows of the bot created at or after {@code since} — the per-bot hourly cap. */
  int countVisitorMessagesSince(BotId botId, Instant since);

  /** The lowest VISITOR seq of the session: the one whose forward carries the AI-chat context. */
  Optional<Long> firstVisitorSeq(WebChatSessionId sessionId);

  /** The VISITOR row whose forward has this wamid, scoped to the bot. */
  Optional<WebChatMessage> findByForwardWamid(BotId botId, String wamid);

  /** HELD rows of the bot, oldest first. */
  List<WebChatMessage> findHeld(BotId botId);

  /** One conditional UPDATE HELD → SENDING. True when this call won the row — the post path and
   *  the owner-message flush can both see the same HELD row. */
  boolean claimForSend(long seq);

  void markSent(long seq, String wamid);

  void markFailed(long seq);

  void markExpired(long seq);
}
