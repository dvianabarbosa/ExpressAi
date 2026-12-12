package com.expressai.domain.entity;

import com.expressai.domain.id.BotId;
import com.expressai.domain.id.WebChatSessionId;
import java.time.Instant;
import java.util.Objects;

/** One bubble of a web chat session — the wire log the widget polls. {@code seq} is assigned by
 *  the database on insert (null before). Only VISITOR rows are forwarded to the owner's phone, so
 *  only they carry a forward state and wamid. */
public record WebChatMessage(
    Long seq,
    WebChatSessionId sessionId,
    BotId botId,
    Direction direction,
    String text,
    ForwardState forwardState,
    String forwardWamid,
    Instant createdAt) {

  public enum Direction { VISITOR, AGENT }

  /** HELD waits for the owner's 24h window; SENDING is claimed by one sender; EXPIRED was held
   *  longer than a day and is never sent. */
  public enum ForwardState { HELD, SENDING, SENT, FAILED, EXPIRED }

  public WebChatMessage {
    Objects.requireNonNull(sessionId, "sessionId");
    Objects.requireNonNull(botId, "botId");
    Objects.requireNonNull(direction, "direction");
    Objects.requireNonNull(text, "text");
    Objects.requireNonNull(createdAt, "createdAt");
  }

  /** A visitor message. {@code forward} is false when the bot has no linked admin phone: the
   *  message then lives only in the dashboard thread and carries no forward state. */
  public static WebChatMessage visitor(
      WebChatSessionId sessionId, BotId botId, String text, Instant now, boolean forward) {
    return new WebChatMessage(null, sessionId, botId, Direction.VISITOR, text,
        forward ? ForwardState.HELD : null, null, now);
  }

  public static WebChatMessage agent(
      WebChatSessionId sessionId, BotId botId, String text, Instant now) {
    return new WebChatMessage(null, sessionId, botId, Direction.AGENT, text, null, null, now);
  }
}
