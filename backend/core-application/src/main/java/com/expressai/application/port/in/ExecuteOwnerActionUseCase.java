package com.expressai.application.port.in;

import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.PendingOwnerAction;

/** Executes approved email and calendar proposals and records their outcomes. */
public interface ExecuteOwnerActionUseCase {

  /** @param ran true only when the side effect actually happened */
  record Outcome(boolean ran, String message) {}

  /** Runs the action and records it in the ledger. */
  Outcome run(Bot bot, PendingOwnerAction action);

  /** Runs the action. @return the owner-facing outcome message (es default, en for English). */
  default String execute(Bot bot, PendingOwnerAction action) {
    return run(bot, action).message();
  }
}
