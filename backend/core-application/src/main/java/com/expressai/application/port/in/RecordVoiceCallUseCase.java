package com.expressai.application.port.in;

import java.time.Instant;

/** Persists a finished voice call and surfaces it in the customer's conversation thread. Without
 *  this, a call leaves no trace anywhere: the owner reads WhatsApp, not a call log, so a
 *  completed call that never becomes a message is a call the owner will never know happened.
 *
 *  <p>The agent normally already knows {@code conversationId} — {@code
 *  BuildVoiceSessionContextUseCase} handed it back at the start of the call. But when that earlier
 *  call failed (bot not found, capability missing, a transient error, bad input — any case where
 *  the backend itself is up), the agent never received one, and without an alternative the call
 *  would leave no trace at all: exactly the scenario the write-back exists to prevent. {@code
 *  calledNumberE164}/{@code callerE164} is that alternative — the same resolution
 *  {@code BuildVoiceSessionContextUseCase} performs (find the bot by number, get-or-create the
 *  conversation) is repeated here, deliberately without its capability check: a bot that refused
 *  the call for lacking {@code VOICE_CALLS} still had a customer call it, and that contact is
 *  worth recording even though the call itself was never served. */
public interface RecordVoiceCallUseCase {

  void record(Command command);

  /** @param conversationId  the id {@code BuildVoiceSessionContextUseCase} handed back at the
   *                         start of the call. Mutually exclusive with {@code calledNumberE164}/
   *                         {@code callerE164} — exactly one of the two conversation sources must
   *                         be supplied. When given, an unknown id is rejected rather than
   *                         silently dropped.
   *  @param calledNumberE164 the bot's own number that was dialled, digits only, no '+'. Supplied
   *                         instead of {@code conversationId} when the agent never resolved one
   *                         (the {@code /session} call failed) — resolves to a conversation the
   *                         same way {@code BuildVoiceSessionContextUseCase} does, creating one if
   *                         none exists yet.
   *  @param callerE164      the caller's number, digits only, no '+' — required alongside
   *                         {@code calledNumberE164}, ignored when {@code conversationId} is given
   *  @param externalCallId the telephony side's own call id (a LiveKit {@code SCL_...} id) —
   *                        the dedupe key that turns a retried write-back into a no-op instead of
   *                        a duplicate row and a duplicate customer-visible bubble
   *  @param direction       e.g. "INBOUND" — free-form, see {@link com.expressai.domain.entity.VoiceCall}
   *  @param outcome         e.g. "COMPLETED", "NO_ANSWER"
   *  @param transcript      plain text only — no audio is ever stored
   *  @param summary         nullable one-line summary, rendered into the conversation bubble
   *  @param paidBy          who paid for the call's OpenAI models, as {@code /session} reported it;
   *                         null (an older agent, a call that never got a session) means the
   *                         platform */
  record Command(
      String conversationId,
      String calledNumberE164,
      String callerE164,
      String externalCallId,
      String direction,
      String outcome,
      Instant startedAt,
      Instant endedAt,
      int durationSeconds,
      String transcript,
      String summary,
      com.expressai.domain.enums.PaidBy paidBy) {

    public Command(String conversationId, String calledNumberE164, String callerE164,
        String externalCallId, String direction, String outcome, Instant startedAt,
        Instant endedAt, int durationSeconds, String transcript, String summary) {
      this(conversationId, calledNumberE164, callerE164, externalCallId, direction, outcome,
          startedAt, endedAt, durationSeconds, transcript, summary, null);
    }
  }
}
