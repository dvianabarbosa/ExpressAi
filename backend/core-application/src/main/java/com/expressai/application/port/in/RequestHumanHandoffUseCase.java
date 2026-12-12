package com.expressai.application.port.in;

/** Turns "a human will take over this conversation" into something real: pauses the bot on a
 *  conversation and leaves a trace of why, so an owner who opens the thread later — rather than
 *  happening to be watching it live — already sees what the customer needed. Closes the gap
 *  opened on 2026-08-05, when the owner-facing prompt started promising a handover that nothing
 *  actually performed.
 *
 *  <p>Crosses two untrusted boundaries: the voice agent's {@code POST /api/internal/voice/handoff}
 *  (a conversationId it received from a prior session call, but still a different process) and,
 *  indirectly, the LLM's {@code request_human_handoff} tool, whose {@code reason} argument is
 *  model-generated text. Both must be validated here rather than trusted from the caller.
 *
 *  <p>Idempotent — a repeated handoff on an already-paused conversation just refreshes the pause
 *  and appends another trace; it never errors or duplicates the pause. */
public interface RequestHumanHandoffUseCase {

  void request(Command command);

  /** @param conversationId the thread to hand off; must resolve to a real conversation
   *  @param reason         a short, human-readable line: what the customer needs. Must not be
   *                         blank — it is the whole point of the trace the owner will read
   *  @param channel        where the handoff was triggered from, e.g. {@code "WHATSAPP"} or
   *                         {@code "VOICE"} — free-form, rendered into the trace for the owner */
  record Command(String conversationId, String reason, String channel) {}
}
