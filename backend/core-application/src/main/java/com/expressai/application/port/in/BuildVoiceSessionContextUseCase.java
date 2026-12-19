package com.expressai.application.port.in;

import java.util.List;

/** Assembles everything a voice agent needs to answer one inbound call as a specific bot: the
 *  bot's personality, the same live business context the WhatsApp/Instagram ingest inject
 *  (menu of the day, order cutoff, batch pre-order, vacation), and voice-only guardrails (the
 *  AI-disclosure preamble, plain-text delivery rules, the deterministic vacation/transfer
 *  notices). The agent itself holds no business logic — everything it may say originates here. */
public interface BuildVoiceSessionContextUseCase {

  VoiceSessionContext build(Command command);

  /** @param calledNumberE164 the bot's own number that was dialled, digits only, no '+' — the
   *                          SIP leg's only identifier, resolved against {@code bots.whatsapp_number}
   *  @param callerE164       the caller's number, digits only, no '+' */
  record Command(String calledNumberE164, String callerE164) {}

  /** {@code instructions} is the single prompt the classic Realtime engine reads. {@code
   *  voiceInstructions} / {@code backendInstructions} are the same facts split for GPT-Live
   *  (spec 2026-09-14): the voice model gets persona, delivery rules, prices and a delegation
   *  contract with NO tool names and NO ids; the delegated Responses model gets the ids, the
   *  tool rules and the time context. Both are always populated.
   *
   *  <p>No API key rides this response: the voice agent runs its OpenAI models on its own
   *  environment key (spec ai-allowance). */
  record VoiceSessionContext(
      String botId,
      String conversationId,
      String instructions,
      String greetingInstruction,
      String voiceInstructions,
      String backendInstructions,
      String language,
      boolean onVacation,
      boolean transferAvailable,
      boolean remindersEnabled,
      List<CatalogItem> catalog) {}

  /** One catalog product the agent may offer and order by id. The agent refers to it as
   *  {@code sellableId} rather than by a name it heard over the phone — the backend, not a fuzzy
   *  match against speech, is the source of truth for what that id actually buys. {@code
   *  sellableId} is the Meta retailer id; the field name is the wire contract with
   *  {@code voice/agent.py}. {@code stock} is null when untracked (no stock enforcement). */
  record CatalogItem(String sellableId, String name, long priceMinor, String currency, Integer stock) {}
}
