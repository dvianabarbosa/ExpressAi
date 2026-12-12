package com.expressai.domain.entity;

import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.WebChatSessionId;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;

/** One website visitor talking to the bot's owner through the admin thread (spec
 *  2026-09-25-web-chat-relay-design). A visitor has no phone number, so {@code code} (and the
 *  optional {@code visitorName} they typed) is what tells sessions apart in forwards;
 *  {@code alertedAt} is set when the closed-window template went out and cleared on flush, so a
 *  quiet afternoon costs one template per session, not one per message. {@code conversationId}
 *  is the visitor's WEB-channel thread in the dashboard (null for sessions opened before V119). */
public record WebChatSession(
    WebChatSessionId id,
    BotId botId,
    String code,
    String visitorName,
    String context,
    Instant createdAt,
    Instant lastVisitorAt,
    Instant alertedAt,
    ConversationId conversationId) {

  /** A session nobody wrote to for this long is closed: the owner's context is gone too. */
  public static final Duration IDLE_LIMIT = Duration.ofHours(24);

  public WebChatSession {
    Objects.requireNonNull(id, "id");
    Objects.requireNonNull(botId, "botId");
    Objects.requireNonNull(code, "code");
    Objects.requireNonNull(createdAt, "createdAt");
    Objects.requireNonNull(lastVisitorAt, "lastVisitorAt");
  }

  public boolean isExpired(Instant now) {
    return now.isAfter(lastVisitorAt.plus(IDLE_LIMIT));
  }

  public WebChatSession visitorWrote(Instant now) {
    return new WebChatSession(
        id, botId, code, visitorName, context, createdAt, now, alertedAt, conversationId);
  }

  public WebChatSession alerted(Instant now) {
    return new WebChatSession(
        id, botId, code, visitorName, context, createdAt, lastVisitorAt, now, conversationId);
  }

  public WebChatSession withoutAlert() {
    return new WebChatSession(
        id, botId, code, visitorName, context, createdAt, lastVisitorAt, null, conversationId);
  }
}
