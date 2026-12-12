package com.expressai.application.port.in;

import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.PendingOwnerAction;

/** Settles a gated owner-agent action AFTER the router read the owner's answer. Deterministic by
 *  contract: no LLM is involved between that answer and the side effect — or the absence of one.
 *
 *  <p>Both outcomes are settled here, and both are written to the action ledger, because the
 *  agent cannot be trusted to remember which happened. Cancelling used to be a silent row
 *  delete; the agent then read its own "reply SÍ" message, saw owner text that looked like
 *  consent, and reported the email as sent (prod, 2026-08-30). */
public interface ExecuteOwnerActionUseCase {

  /** @param ran true only when the side effect actually happened */
  record Outcome(boolean ran, String message) {}

  /** Runs the action and records it in the ledger. */
  Outcome run(Bot bot, PendingOwnerAction action);

  /** Runs the action. @return the owner-facing outcome message (es default, en for English). */
  default String execute(Bot bot, PendingOwnerAction action) {
    return run(bot, action).message();
  }

  /** Voids the action without running it. @return the owner-facing cancellation message. */
  String cancel(Bot bot, PendingOwnerAction action);
}
