package com.expressai.application.port.in;

import com.expressai.domain.entity.AssistantProposal;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.WhatsappJid;

/** The owner's decision on a proposal card. Deterministic: no model sits between the click and
 *  the side effect. */
public interface AssistantProposalUseCase {

  /** @param editedText for a knowledge entry, the body as the owner rewrote it; otherwise null */
  AssistantProposal approve(UserId userId, BotId botId, String proposalId, String editedText);

  AssistantProposal decline(UserId userId, BotId botId, String proposalId);

  /** Rechecks the live link and the proposal's thread. False means silently drop the input. */
  boolean settleWhatsapp(BotId botId, WhatsappJid sender, String proposalId, boolean approve);

  /** Expires every proposal nobody decided in time. @return how many */
  int expire();
}
