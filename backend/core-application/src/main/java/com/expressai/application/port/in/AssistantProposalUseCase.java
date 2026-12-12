package com.expressai.application.port.in;

import com.expressai.domain.entity.AssistantProposal;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;

/** The owner's decision on a proposal card. Deterministic: no model sits between the click and
 *  the side effect. */
public interface AssistantProposalUseCase {

  /** @param editedText for a knowledge entry, the body as the owner rewrote it; otherwise null */
  AssistantProposal approve(UserId userId, BotId botId, String proposalId, String editedText);

  AssistantProposal decline(UserId userId, BotId botId, String proposalId);

  /** Expires every proposal nobody decided in time. @return how many */
  int expire();
}
