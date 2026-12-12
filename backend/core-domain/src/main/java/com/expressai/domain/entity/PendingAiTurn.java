package com.expressai.domain.entity;

import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;

/** A conversation that owes an AI turn, as handed to the worker by a successful claim.
 *
 *  <p>{@code revision} is the value the claim observed. The worker passes it back when the turn
 *  finishes so the row is deleted only if no new message re-armed it in the meantime — see
 *  {@code PendingAiTurnRepository#completeIfUnchanged}. */
public record PendingAiTurn(ConversationId conversationId, BotId botId, long revision) {}
