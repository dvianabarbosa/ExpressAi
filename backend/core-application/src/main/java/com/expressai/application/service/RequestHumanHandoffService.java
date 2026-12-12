package com.expressai.application.service;

import com.expressai.application.port.in.RequestHumanHandoffUseCase;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.exception.ConversationNotFoundException;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.MessageId;
import java.time.Instant;
import java.util.Objects;
import org.springframework.stereotype.Service;

/** Backs both handoff entry points: the voice agent's {@code POST /api/internal/voice/handoff}
 *  (via {@link #request}, which owns its own repository fetch/save since the controller holds no
 *  in-memory {@link Conversation}) and the {@code request_human_handoff} LLM tool, dispatched from
 *  {@link IngestIncomingWhatsappMessageService}, which already holds the in-memory conversation
 *  the ingest turn will save at the end anyway — routing that path through {@link #request} too
 *  would fetch a second, independent copy and let the ingest turn's later, stale {@code save}
 *  overwrite the pause this method just committed. {@link #applyHandoff} is the one place the
 *  actual mutation lives, so neither path can drift from the other.
 *
 *  <p>No email: email was removed as a customer-facing channel on 2026-08-05 (see PRODUCT
 *  history), so the only trace of a handoff is the conversation itself. */
@Service
public final class RequestHumanHandoffService implements RequestHumanHandoffUseCase {

  /** Prefix on the handoff trace, so {@code AnthropicAiGateway} (adapter-external) can tell it
   *  apart from real customer text when the conversation resumes — unlike the {@code manualReply}
   *  domain flag {@code MANUAL_REPLY_PREFIX} rides on, there is no boolean flag for "this
   *  USER-role message is a system note", so the marker text itself is the only signal. Without
   *  it, a resumed model reads back its own past paraphrase of "why we handed off" as if the
   *  customer had just said it — see task-4 review round 2, finding F2.
   *
   *  <p>{@code public}, not package-private: {@code adapter-external} already compiles against
   *  {@code core-application} (it implements {@link com.expressai.application.port.out.AiGateway}),
   *  so {@code AnthropicAiGateway} imports this constant directly instead of keeping its own copy
   *  of the literal. Two independently-typed copies of the same string can drift silently — if
   *  they ever did, the disclaimer would stop firing with every other test still green (final
   *  whole-branch review, finding F4). */
  public static final String HANDOFF_NOTE_MARKER = "[Traspaso a humano]";

  private final ConversationRepository conversations;
  private final IdGenerator ids;
  private final Clock clock;

  public RequestHumanHandoffService(
      ConversationRepository conversations, IdGenerator ids, Clock clock) {
    this.conversations = Objects.requireNonNull(conversations, "conversations");
    this.ids = Objects.requireNonNull(ids, "ids");
    this.clock = Objects.requireNonNull(clock, "clock");
  }

  @Override
  public void request(Command command) {
    // conversationId crosses a process boundary (the voice agent's own prior session call) and is
    // not trusted input — ConversationId.of fails fast on blank, and an unknown id must fail
    // loudly too: a silently dropped handoff is a customer left waiting with nobody told.
    ConversationId id = ConversationId.of(command.conversationId());
    Conversation conversation = conversations.findById(id)
        .orElseThrow(() -> new ConversationNotFoundException(id));

    applyHandoff(conversation, command.reason(), command.channel(), ids, clock.now());
    conversations.save(conversation);
  }

  /** Pauses the bot and traces why, atomically — the one mutation both call sites above share.
   *  Reuses {@link Conversation#pauseBot}, the exact mechanism {@link PauseConversationBotService}
   *  uses for an owner-initiated pause: a handover is a pause either way, just triggered by the
   *  bot/voice-agent instead of the owner's panel. Idempotent — pausing an already-paused
   *  conversation just refreshes {@code botPausedAt}, and each call appends its own trace rather
   *  than erroring on the repeat.
   *
   *  <p>The trace is appended as a USER-authored note — the same idiom
   *  {@code IngestIncomingWhatsappMessageService} already uses for other system-observed customer
   *  actions recorded while the bot is paused (e.g. its "[Pre-pedido] ..." trace). That, rather
   *  than a parallel "needs attention" flag, is what makes the thread surface as unread: it stamps
   *  {@code lastInboundAt}, which is exactly what {@link Conversation#hasUnreadForOwner} checks.
   *
   *  <p>Unlike those other traces, though, this one is the MODEL's own paraphrase, not literal
   *  customer text — so it's prefixed with {@link #HANDOFF_NOTE_MARKER} rather than a plain
   *  bracket tag, letting {@code AnthropicAiGateway} recognise it and warn a resumed model not to
   *  mistake it for something the customer said (see that class's {@code HANDOFF_NOTE_DISCLAIMER}). */
  static void applyHandoff(
      Conversation conversation, String reason, String channel, IdGenerator ids, Instant now) {
    String trimmedReason = requireNonBlank(reason, "reason");
    String trimmedChannel = requireNonBlank(channel, "channel");
    conversation.appendUserMessage(
        MessageId.of(ids.newId()),
        HANDOFF_NOTE_MARKER + " (" + trimmedChannel + ") " + trimmedReason,
        now,
        com.expressai.domain.enums.MessageOrigin.HANDOFF);
    conversation.pauseBot(now);
  }

  private static String requireNonBlank(String value, String field) {
    if (value == null || value.isBlank()) {
      throw new IllegalArgumentException(field + " must not be blank");
    }
    return value.trim();
  }
}
