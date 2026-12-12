package com.expressai.application.port.in;

import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.entity.WebChatMessage;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.WebChatSessionId;
import java.time.Instant;
import java.util.List;

/** A website visitor talks to a person (spec 2026-09-25-web-chat-relay-design). Each session is
 *  a WEB-channel conversation in the dashboard; when the bot has a linked admin phone, visitor
 *  messages are also forwarded there. The first three calls are the public API; the next two are
 *  the ingest side (owner-thread branch of the WhatsApp inbound path); the last is the dashboard
 *  reply path. */
public interface WebChatRelayUseCase {

  OpenedSession open(BotId botId, String visitorName, String context);

  PostedMessage post(BotId botId, WebChatSessionId sessionId, String text);

  List<WebChatMessage> messagesAfter(BotId botId, WebChatSessionId sessionId, long afterSeq);

  /** Routes the owner's swipe-reply to the session whose forward it quotes. False when
   *  {@code quotedWamid} is not a forward of this bot — the message then goes to the admin agent
   *  as before. Never throws. */
  boolean relayOwnerReply(Bot bot, String quotedWamid, String text, Instant now);

  /** Sends every held forward (younger than a day) into the admin thread: the owner just wrote,
   *  so the service window is open. Never throws. */
  void flushHeld(Bot bot, Conversation ownerThread, Instant now);

  /** Delivers a reply the owner wrote in a WEB conversation (dashboard or public API) to the
   *  visitor's widget. The caller has already appended it to the conversation. */
  void deliverToVisitor(Conversation webConversation, String text, Instant now);

  record OpenedSession(WebChatSessionId id, String code) {}

  /** SENT: forwarded to the owner's phone now. QUEUED: held for the owner's 24h window.
   *  RECEIVED: no admin phone linked — the message is in the dashboard thread only. */
  enum Delivery { SENT, QUEUED, RECEIVED }

  record PostedMessage(long seq, Delivery delivery) {}
}
